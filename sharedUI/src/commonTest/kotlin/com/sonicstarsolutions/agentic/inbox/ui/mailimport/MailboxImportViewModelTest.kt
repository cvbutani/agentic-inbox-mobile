package com.sonicstarsolutions.agentic.inbox.ui.mailimport

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportCounts
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportFailure
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSecurity
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CancelImapImportUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DismissImapImportFailuresUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetImapImportStatusUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RetryFailedImapImportUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.StartImapImportUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.TestImapConnectionUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeImportRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MailboxImportViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val idle = ImportStatus(status = ImportJobStatus.IDLE)

    private fun status(
        jobStatus: ImportJobStatus,
        imported: Int = 0,
        skipped: Int = 0,
        failed: Int = 0,
        total: Int = 0,
        failures: List<ImportFailure> = emptyList(),
        failureCount: Int = failures.size,
        error: String? = null,
    ) = ImportStatus(
        status = jobStatus,
        totals = com.sonicstarsolutions.agentic.inbox.domain.model.ImportTotals(1, total),
        counts = ImportCounts(imported, skipped, failed),
        failures = failures,
        failureCount = failureCount,
        error = error,
    )

    private fun probe() = com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult(
        folders = listOf(
            com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder("INBOX", "INBOX", 10, "inbox"),
            com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder("Junk", "Junk", 4, null),
            com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder("Clients", "Clients", 6, "new:Clients"),
        ),
        totalMessages = 16,
    )

    private fun buildViewModel(repository: FakeImportRepository): MailboxImportViewModel =
        MailboxImportViewModel(
            testConnectionUseCase = TestImapConnectionUseCase(repository),
            startImportUseCase = StartImapImportUseCase(repository),
            getStatusUseCase = GetImapImportStatusUseCase(repository),
            cancelImportUseCase = CancelImapImportUseCase(repository),
            retryFailedUseCase = RetryFailedImapImportUseCase(repository),
            dismissFailuresUseCase = DismissImapImportFailuresUseCase(repository),
            mailboxId = "mb1",
        )

    private fun MailboxImportViewModel.fillCredentials(username: String = "me@gmail.com", password: String = "secret-pw") {
        onUsernameChanged(username)
        onPasswordChanged(password)
    }

    private fun MailboxImportViewModel.probeConnection(repository: FakeImportRepository) {
        repository.testResult = Result.success(probe())
        fillCredentials()
        testConnection()
    }

    // -- initial load ---------------------------------------------------------------------------

    @Test
    fun `loads the status on open and shows the wizard for an idle mailbox`() = runTest {
        val repository = FakeImportRepository(statusResult = Result.success(idle))
        val viewModel = buildViewModel(repository)

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertNull(state.loadError)
        assertEquals(ImportJobStatus.IDLE, state.status?.status)
        assertTrue(state.showWizard)
        assertEquals(listOf("mb1"), repository.statusCalls)
        assertEquals("", viewModel.password.value)
        assertEquals("", viewModel.retryPassword.value)
    }

    @Test
    fun `a stale initial refresh cannot overwrite a newer started import`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeImportRepository(
            statusResult = Result.success(idle),
            startResult = Result.success(status(ImportJobStatus.RUNNING, total = 16)),
        )
        repository.statusGate = gate
        val viewModel = buildViewModel(repository)
        assertEquals(1, repository.statusCalls.size, "initial refresh is in flight")

        // The user fills the form and starts an import before the slow refresh comes back.
        viewModel.probeConnection(repository)
        viewModel.startImport()
        assertEquals(ImportJobStatus.RUNNING, viewModel.state.value.status?.status)

        // The older refresh now resolves with the old IDLE status and must be ignored.
        repository.statusResult = Result.success(idle)
        gate.complete(Unit)

        assertEquals(ImportJobStatus.RUNNING, viewModel.state.value.status?.status)
        viewModel.onScreenStopped()
    }

    @Test
    fun `a failed initial load shows the error and retry loads again`() = runTest {
        val repository = FakeImportRepository(statusResult = Result.failure(RuntimeException("offline")))
        val viewModel = buildViewModel(repository)
        assertEquals("offline", viewModel.state.value.loadError)
        assertFalse(viewModel.state.value.loading)

        repository.statusResult = Result.success(status(ImportJobStatus.DONE))
        viewModel.retry()

        assertNull(viewModel.state.value.loadError)
        assertEquals(ImportJobStatus.DONE, viewModel.state.value.status?.status)
        assertEquals(2, repository.statusCalls.size)
    }

    @Test
    fun `a failed refresh with a loaded status only reports a snackbar`() = runTest {
        val repository = FakeImportRepository(statusResult = Result.success(status(ImportJobStatus.DONE)))
        val viewModel = buildViewModel(repository)
        repository.statusResult = Result.failure(RuntimeException("network down"))
        viewModel.onScreenStopped()
        viewModel.onScreenStarted()

        assertEquals("network down", viewModel.state.value.message)
        assertNull(viewModel.state.value.loadError)
        assertEquals(ImportJobStatus.DONE, viewModel.state.value.status?.status)
    }

    // -- polling --------------------------------------------------------------------------------

    @Test
    fun `a running status polls with backoff, stops on done and reflects progress`() = runTest {
        val running = status(ImportJobStatus.RUNNING, imported = 1, total = 100)
        val repository = FakeImportRepository(statusResult = Result.success(running))
        val viewModel = buildViewModel(repository)
        try {
            assertEquals(1, repository.statusCalls.size)
            assertEquals(ImportJobStatus.RUNNING, viewModel.state.value.status?.status)

            // Unchanged status: first poll after the initial delay, then the delay grows to 1500ms.
            advanceTimeBy(MailboxImportViewModel.INITIAL_POLL_DELAY_MS + 1)
            assertEquals(2, repository.statusCalls.size)
            advanceTimeBy(MailboxImportViewModel.INITIAL_POLL_DELAY_MS + 1)
            assertEquals(2, repository.statusCalls.size, "a stalled job should back off")
            advanceTimeBy(501)
            assertEquals(3, repository.statusCalls.size)

            // Progress resets the delay to the initial interval and updates the screen.
            repository.statusResult = Result.success(status(ImportJobStatus.RUNNING, imported = 40, total = 100))
            advanceTimeBy(2251) // the third poll backed off to 2250ms
            assertEquals(4, repository.statusCalls.size)
            assertEquals(40, viewModel.state.value.status?.counts?.imported)
            advanceTimeBy(MailboxImportViewModel.INITIAL_POLL_DELAY_MS + 1)
            assertEquals(5, repository.statusCalls.size)

            // Job finishes: the next poll lands on done and polling stops.
            repository.statusResult = Result.success(status(ImportJobStatus.DONE, imported = 100, total = 100))
            advanceTimeBy(MailboxImportViewModel.nextPollDelay(MailboxImportViewModel.INITIAL_POLL_DELAY_MS) + 1)
            assertEquals(ImportJobStatus.DONE, viewModel.state.value.status?.status)
            val callsAtDone = repository.statusCalls.size
            advanceTimeBy(30_000)
            assertEquals(callsAtDone, repository.statusCalls.size)
        } finally {
            viewModel.onScreenStopped()
        }
    }

    @Test
    fun `stopping the screen cancels polling and resuming refreshes once`() = runTest {
        val running = status(ImportJobStatus.RUNNING, imported = 1, total = 100)
        val repository = FakeImportRepository(statusResult = Result.success(running))
        val viewModel = buildViewModel(repository)
        try {
            assertEquals(1, repository.statusCalls.size)

            viewModel.onScreenStopped()
            advanceTimeBy(60_000)
            assertEquals(1, repository.statusCalls.size, "no polling while the screen is away")

            repository.statusResult = Result.success(status(ImportJobStatus.DONE, imported = 100, total = 100))
            viewModel.onScreenStarted()
            assertEquals(2, repository.statusCalls.size)
            assertEquals(ImportJobStatus.DONE, viewModel.state.value.status?.status)

            advanceTimeBy(60_000)
            assertEquals(2, repository.statusCalls.size)
            // The initial resume call is idempotent while the screen is already active.
            viewModel.onScreenStarted()
            assertEquals(2, repository.statusCalls.size)
        } finally {
            viewModel.onScreenStopped()
        }
    }

    @Test
    fun `poll failures keep polling with backoff`() = runTest {
        val running = status(ImportJobStatus.RUNNING, imported = 1, total = 100)
        val repository = FakeImportRepository(statusResult = Result.success(running))
        val viewModel = buildViewModel(repository)
        try {
            repository.statusResult = Result.failure(RuntimeException("transient"))

            advanceTimeBy(MailboxImportViewModel.INITIAL_POLL_DELAY_MS + 1)
            assertEquals(2, repository.statusCalls.size)
            assertEquals(ImportJobStatus.RUNNING, viewModel.state.value.status?.status)
            // Backoff grew to 1500ms; nothing more on a shorter advance.
            advanceTimeBy(1001)
            assertEquals(2, repository.statusCalls.size)
            advanceTimeBy(501)
            assertEquals(3, repository.statusCalls.size)
        } finally {
            viewModel.onScreenStopped()
        }
    }

    @Test
    fun `nextPollDelay grows by one and a half and caps`() {
        assertEquals(1500, MailboxImportViewModel.nextPollDelay(1000))
        assertEquals(2250, MailboxImportViewModel.nextPollDelay(1500))
        assertEquals(3375, MailboxImportViewModel.nextPollDelay(2250))
        assertEquals(8000, MailboxImportViewModel.nextPollDelay(6000))
        assertEquals(8000, MailboxImportViewModel.nextPollDelay(8000))
    }

    // -- connection form ------------------------------------------------------------------------

    @Test
    fun `selecting a provider fills in its host, port and security`() = runTest {
        val viewModel = buildViewModel(FakeImportRepository())
        assertEquals("gmail", viewModel.state.value.providerId)
        assertEquals("imap.gmail.com", viewModel.state.value.host)
        assertEquals("993", viewModel.state.value.port)
        assertEquals(ImportSecurity.TLS, viewModel.state.value.security)

        viewModel.selectProvider("icloud")
        assertEquals("imap.mail.me.com", viewModel.state.value.host)
        assertEquals("993", viewModel.state.value.port)
        viewModel.selectProvider("other")
        assertEquals("", viewModel.state.value.host)
        assertEquals("993", viewModel.state.value.port)
        viewModel.onSecurityChanged(ImportSecurity.STARTTLS)
        viewModel.onPortChanged("143")
        assertEquals(ImportSecurity.STARTTLS, viewModel.state.value.security)
        assertEquals("143", viewModel.state.value.port)
    }

    @Test
    fun `provider selection keeps the username and password and unknown ids are ignored`() = runTest {
        val viewModel = buildViewModel(FakeImportRepository())
        viewModel.fillCredentials()
        viewModel.selectProvider("nope")
        assertEquals("gmail", viewModel.state.value.providerId)
        viewModel.selectProvider("fastmail")
        assertEquals("me@gmail.com", viewModel.state.value.username)
        assertEquals("secret-pw", viewModel.password.value)
    }

    @Test
    fun `port input keeps digits only and connectionComplete requires host port and username`() = runTest {
        val viewModel = buildViewModel(FakeImportRepository())
        viewModel.onPortChanged("14a3x")
        assertEquals("143", viewModel.state.value.port)
        viewModel.onPortChanged("123456")
        assertEquals("12345", viewModel.state.value.port)

        assertFalse(viewModel.state.value.connectionComplete, "no username yet")
        viewModel.onUsernameChanged("me@gmail.com")
        assertTrue(viewModel.state.value.connectionComplete)
        viewModel.onHostChanged("   ")
        assertFalse(viewModel.state.value.connectionComplete)
        viewModel.onHostChanged("imap.gmail.com")
        viewModel.onUsernameChanged("")
        assertFalse(viewModel.state.value.connectionComplete)
        viewModel.onUsernameChanged("me@gmail.com")
        viewModel.onPortChanged("0")
        assertFalse(viewModel.state.value.connectionComplete)
        viewModel.onPortChanged("70000")
        assertFalse(viewModel.state.value.connectionComplete)
        viewModel.onPortChanged("993")
        assertTrue(viewModel.state.value.connectionComplete)
    }

    // -- test connection ------------------------------------------------------------------------

    @Test
    fun `test connection sends the trimmed connection and fills the folder map from suggestions`() = runTest {
        val repository = FakeImportRepository(statusResult = Result.success(idle))
        val viewModel = buildViewModel(repository)
        viewModel.onUsernameChanged("  me@gmail.com  ")
        viewModel.onPasswordChanged("secret-pw")
        repository.testResult = Result.success(probe())

        viewModel.testConnection()

        val (mailboxId, connection) = repository.testCalls.single()
        assertEquals("mb1", mailboxId)
        assertEquals("imap.gmail.com", connection.host)
        assertEquals(993, connection.port)
        assertEquals(ImportSecurity.TLS, connection.security)
        assertEquals("me@gmail.com", connection.username)
        assertEquals("secret-pw", connection.password)

        val state = viewModel.state.value
        assertFalse(state.testing)
        assertEquals(probe(), state.probe)
        assertNull(state.actionError)
        assertEquals(mapOf("INBOX" to "inbox", "Junk" to null, "Clients" to "new:Clients"), state.folderMap)
        assertEquals(16, state.selectedTotals.messages)
        assertEquals(2, state.selectedTotals.folders)
        // The password stays in memory for Start, never inside the UI state snapshot.
        assertEquals("secret-pw", viewModel.password.value)
        assertFalse(state.toString().contains("secret-pw"))
    }

    @Test
    fun `test connection does nothing without a username, password or valid port`() = runTest {
        val repository = FakeImportRepository()
        val viewModel = buildViewModel(repository)
        viewModel.testConnection()
        viewModel.fillCredentials(password = "")
        viewModel.testConnection()
        viewModel.fillCredentials()
        viewModel.onPortChanged("")
        viewModel.testConnection()
        viewModel.onPortChanged("99999")
        viewModel.testConnection()
        assertTrue(repository.testCalls.isEmpty())
    }

    @Test
    fun `a second test while one is in flight is ignored`() = runTest {
        val repository = FakeImportRepository()
        repository.testGate = CompletableDeferred()
        val viewModel = buildViewModel(repository)
        viewModel.fillCredentials()

        viewModel.testConnection()
        assertTrue(viewModel.state.value.testing)
        viewModel.testConnection()
        assertEquals(1, repository.testCalls.size)

        repository.testGate!!.complete(Unit)
        assertFalse(viewModel.state.value.testing)
    }

    @Test
    fun `a failed test shows a friendly auth error and never the password`() = runTest {
        val repository = FakeImportRepository()
        repository.testResult = Result.failure(
            ApiException(422, "The server rejected the username or password.", code = "auth"),
        )
        val viewModel = buildViewModel(repository)
        viewModel.fillCredentials(password = "wrong-secret")

        viewModel.testConnection()

        val state = viewModel.state.value
        assertFalse(state.testing)
        assertNull(state.probe)
        assertEquals(
            "Sign-in failed. This provider needs an app password, not your normal password. Check the username too.",
            state.actionError,
        )
        assertFalse(state.actionError!!.contains("wrong-secret"))
    }

    @Test
    fun `changing the connection hides the probe until its own details come back`() = runTest {
        val repository = FakeImportRepository()
        val viewModel = buildViewModel(repository)
        viewModel.probeConnection(repository)
        assertNotNull(viewModel.state.value.probe)

        viewModel.onHostChanged("imap.example.com")
        assertNull(viewModel.state.value.probe)

        viewModel.onHostChanged("imap.gmail.com")
        assertNotNull(viewModel.state.value.probe)
    }

    @Test
    fun `going back from folder mapping clears the probe but keeps the browser fields`() = runTest {
        val repository = FakeImportRepository()
        val viewModel = buildViewModel(repository)
        viewModel.probeConnection(repository)

        viewModel.onWizardBackToConnection()

        val state = viewModel.state.value
        assertNull(state.probe)
        assertTrue(state.folderMap.isEmpty())
        assertEquals("imap.gmail.com", state.host)
        assertEquals("me@gmail.com", state.username)
        assertEquals("secret-pw", viewModel.password.value)
    }

    // -- folder mapping & start -----------------------------------------------------------------

    @Test
    fun `changing folder targets updates the totals`() = runTest {
        val repository = FakeImportRepository()
        val viewModel = buildViewModel(repository)
        viewModel.probeConnection(repository)
        assertEquals(16, viewModel.state.value.selectedTotals.messages)

        viewModel.onFolderTargetChanged("INBOX", null)
        viewModel.onFolderTargetChanged("Junk", "spam")
        viewModel.onFolderTargetChanged("Clients", "archive")

        assertEquals(10, viewModel.state.value.selectedTotals.messages)
        assertEquals(2, viewModel.state.value.selectedTotals.folders)
        assertNull(viewModel.state.value.folderMap["INBOX"])
    }

    @Test
    fun `start sends the folder map, clears the password and starts polling`() = runTest {
        val repository = FakeImportRepository()
        val running = status(ImportJobStatus.RUNNING, total = 16)
        repository.startResult = Result.success(running)
        val viewModel = buildViewModel(repository)
        viewModel.probeConnection(repository)
        viewModel.onFolderTargetChanged("INBOX", null)
        viewModel.onFolderTargetChanged("Junk", "spam")

        viewModel.startImport()

        val call = repository.startCalls.single()
        assertEquals("mb1", call.mailboxId)
        assertEquals("secret-pw", call.connection.password)
        assertEquals(mapOf("INBOX" to null, "Junk" to "spam", "Clients" to "new:Clients"), call.folderMap)

        val state = viewModel.state.value
        assertFalse(state.starting)
        assertEquals(ImportJobStatus.RUNNING, state.status?.status)
        assertFalse(state.wizardOpen)
        assertNull(state.probe)
        assertTrue(state.folderMap.isEmpty())
        assertEquals("Import started", state.message)
        assertEquals("", viewModel.password.value, "the password is dropped once the server has it")

        // The running result kicked off polling.
        advanceTimeBy(MailboxImportViewModel.INITIAL_POLL_DELAY_MS + 1)
        assertEquals(2, repository.statusCalls.size)
        viewModel.onScreenStopped()
    }

    @Test
    fun `start does nothing until a connection was tested`() = runTest {
        val repository = FakeImportRepository()
        val viewModel = buildViewModel(repository)
        viewModel.fillCredentials()
        viewModel.startImport()
        assertTrue(repository.startCalls.isEmpty())
    }

    @Test
    fun `a 409 start says a job is already running and refreshes into the progress screen`() = runTest {
        val repository = FakeImportRepository()
        repository.startResult = Result.failure(
            ApiException(409, "An import is already running for this mailbox", code = "running"),
        )
        val running = status(ImportJobStatus.RUNNING, imported = 2, total = 16)
        val viewModel = buildViewModel(repository)
        viewModel.probeConnection(repository)
        repository.statusResult = Result.success(running)

        viewModel.startImport()

        val state = viewModel.state.value
        assertFalse(state.starting)
        assertFalse(state.wizardOpen)
        assertEquals("An import is already running for this mailbox", state.actionError)
        assertEquals("An import is already running for this mailbox", state.message)
        assertEquals(ImportJobStatus.RUNNING, state.status?.status)
        assertEquals(2, repository.statusCalls.size)
        assertFalse(state.showWizard)
        viewModel.onScreenStopped()
    }

    @Test
    fun `a rejected folder map keeps the wizard open with the error`() = runTest {
        val repository = FakeImportRepository()
        repository.startResult = Result.failure(
            ApiException(400, "Invalid destination for \"INBOX\"", code = "folderMap"),
        )
        val viewModel = buildViewModel(repository)
        viewModel.probeConnection(repository)

        viewModel.startImport()

        val state = viewModel.state.value
        assertFalse(state.starting)
        assertNotNull(state.probe)
        assertEquals("Invalid destination for \"INBOX\"", state.actionError)
        assertEquals("secret-pw", viewModel.password.value)
        assertTrue(state.showWizard)
    }

    // -- cancel ---------------------------------------------------------------------------------

    @Test
    fun `cancel stops the import, stops polling and reports it`() = runTest {
        val running = status(ImportJobStatus.RUNNING, imported = 1, total = 100)
        val canceled = status(ImportJobStatus.CANCELED, imported = 1, total = 100)
        val repository = FakeImportRepository(
            statusResult = Result.success(running),
            cancelResult = Result.success(canceled),
        )
        val viewModel = buildViewModel(repository)

        viewModel.cancelImport()

        assertEquals(listOf("mb1"), repository.cancelCalls)
        val state = viewModel.state.value
        assertFalse(state.cancelling)
        assertEquals(ImportJobStatus.CANCELED, state.status?.status)
        assertEquals("Import stopped", state.message)

        val calls = repository.statusCalls.size
        advanceTimeBy(30_000)
        assertEquals(calls, repository.statusCalls.size)
    }

    @Test
    fun `a second cancel while one is in flight is ignored and failures surface`() = runTest {
        val repository = FakeImportRepository(
            statusResult = Result.success(status(ImportJobStatus.RUNNING)),
            cancelResult = Result.failure(RuntimeException("boom")),
        )
        repository.cancelGate = CompletableDeferred()
        val viewModel = buildViewModel(repository)

        viewModel.cancelImport()
        assertTrue(viewModel.state.value.cancelling)
        viewModel.cancelImport()
        assertEquals(1, repository.cancelCalls.size)
        repository.cancelGate!!.complete(Unit)

        assertFalse(viewModel.state.value.cancelling)
        assertEquals("boom", viewModel.state.value.message)
        viewModel.onScreenStopped()
    }

    // -- retry failed & dismiss -----------------------------------------------------------------

    @Test
    fun `retry failed needs a password, clears it on success and resumes polling`() = runTest {
        val failed = status(
            ImportJobStatus.DONE,
            imported = 5,
            failures = listOf(ImportFailure("INBOX", "INBOX", 12, 1, "boom")),
            failureCount = 1,
        )
        val running = status(ImportJobStatus.RUNNING, total = 5)
        val repository = FakeImportRepository(
            statusResult = Result.success(failed),
            retryResult = Result.success(running),
        )
        val viewModel = buildViewModel(repository)

        viewModel.retryFailed()
        assertTrue(repository.retryCalls.isEmpty())

        viewModel.onRetryPasswordChanged("again")
        viewModel.retryFailed()

        assertEquals(listOf("mb1" to "again"), repository.retryCalls)
        val state = viewModel.state.value
        assertFalse(state.retrying)
        assertNull(state.retryError)
        assertEquals("Retrying failed messages", state.message)
        assertEquals(ImportJobStatus.RUNNING, state.status?.status)
        assertEquals("", viewModel.retryPassword.value)
        assertFalse(state.toString().contains("again"))
        viewModel.onScreenStopped()
    }

    @Test
    fun `a refused retry keeps the typed password and shows the server reason`() = runTest {
        val failed = status(ImportJobStatus.DONE, failures = listOf(ImportFailure("INBOX", "INBOX", 12, 1, "boom")))
        val repository = FakeImportRepository(
            statusResult = Result.success(failed),
            retryResult = Result.failure(
                ApiException(409, "There are no failed messages to retry", code = "retry"),
            ),
        )
        val viewModel = buildViewModel(repository)
        viewModel.onRetryPasswordChanged("again")
        val callsBefore = repository.statusCalls.size

        viewModel.retryFailed()

        val state = viewModel.state.value
        assertFalse(state.retrying)
        assertEquals("There are no failed messages to retry", state.retryError)
        assertEquals("again", viewModel.retryPassword.value)
        assertEquals(callsBefore + 1, repository.statusCalls.size, "conflict refreshes the status")
    }

    @Test
    fun `dismiss failures calls the endpoint and updates the status`() = runTest {
        val failed = status(
            ImportJobStatus.DONE,
            failures = listOf(ImportFailure("INBOX", "INBOX", 12, 1, "boom")),
        )
        val dismissed = status(ImportJobStatus.DONE, failures = emptyList(), failureCount = 0)
        val repository = FakeImportRepository(
            statusResult = Result.success(failed),
            dismissResult = Result.success(dismissed),
        )
        val viewModel = buildViewModel(repository)

        viewModel.dismissFailures()

        assertEquals(listOf("mb1"), repository.dismissCalls)
        val state = viewModel.state.value
        assertFalse(state.dismissing)
        assertEquals(0, state.status?.failureCount)
        assertTrue(state.status?.failures.orEmpty().isEmpty())
    }

    @Test
    fun `a failed dismiss reports a message`() = runTest {
        val repository = FakeImportRepository(
            statusResult = Result.success(status(ImportJobStatus.DONE)),
            dismissResult = Result.failure(RuntimeException("offline")),
        )
        val viewModel = buildViewModel(repository)

        viewModel.dismissFailures()

        assertFalse(viewModel.state.value.dismissing)
        assertEquals("offline", viewModel.state.value.message)
    }

    // -- wizard reset & misc --------------------------------------------------------------------

    @Test
    fun `import more mail opens a clean wizard and clears both passwords`() = runTest {
        val repository = FakeImportRepository(statusResult = Result.success(status(ImportJobStatus.DONE)))
        val viewModel = buildViewModel(repository)
        viewModel.onRetryPasswordChanged("retry-pw")
        viewModel.onHostChanged("imap.example.com")
        viewModel.onUsernameChanged("old@example.com")
        viewModel.onPasswordChanged("secret-pw")

        viewModel.openWizard()

        val state = viewModel.state.value
        assertTrue(state.wizardOpen)
        assertTrue(state.showWizard)
        assertEquals("gmail", state.providerId)
        assertEquals("imap.gmail.com", state.host)
        assertEquals("993", state.port)
        assertEquals("", state.username)
        assertEquals("", viewModel.password.value)
        assertEquals("", viewModel.retryPassword.value)
        assertNull(state.retryError)
        assertNull(state.actionError)
    }

    @Test
    fun `back from a reopened wizard closes it and clears the password, but does nothing when idle`() = runTest {
        val repository = FakeImportRepository(statusResult = Result.success(status(ImportJobStatus.DONE)))
        val viewModel = buildViewModel(repository)
        viewModel.openWizard()
        viewModel.onPasswordChanged("secret-pw")

        viewModel.onWizardBack()

        assertFalse(viewModel.state.value.wizardOpen)
        assertEquals("", viewModel.password.value)

        // Idle status already shows the wizard, so Back has nothing to close.
        val idleRepository = FakeImportRepository(statusResult = Result.success(idle))
        val idleViewModel = buildViewModel(idleRepository)
        idleViewModel.onPasswordChanged("secret-pw")
        idleViewModel.onWizardBack()
        assertTrue(idleViewModel.state.value.showWizard)
        assertEquals("secret-pw", idleViewModel.password.value)
    }

    @Test
    fun `consumeMessage clears the snackbar line`() = runTest {
        val repository = FakeImportRepository(
            statusResult = Result.success(status(ImportJobStatus.RUNNING)),
            cancelResult = Result.success(status(ImportJobStatus.CANCELED)),
        )
        val viewModel = buildViewModel(repository)
        viewModel.cancelImport()
        assertNotNull(viewModel.state.value.message)

        viewModel.consumeMessage()

        assertNull(viewModel.state.value.message)
    }
}
