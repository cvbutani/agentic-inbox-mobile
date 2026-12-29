package com.sonicstarsolutions.agentic.inbox.ui.mailimport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportProvider
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportProviders
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSecurity
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportTotals
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CancelImapImportUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DismissImapImportFailuresUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetImapImportStatusUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RetryFailedImapImportUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.StartImapImportUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.TestImapConnectionUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MailboxImportUiState(
    val loading: Boolean = true,
    /** Set when the initial status load failed — replaces the screen with an error + Retry. */
    val loadError: String? = null,
    val status: ImportStatus? = null,
    /** True while the wizard is open on top of a finished result ("Import more mail"). */
    val wizardOpen: Boolean = false,
    val providerId: String = DEFAULT_PROVIDER_ID,
    val host: String = DEFAULT_PROVIDER.host,
    val port: String = DEFAULT_PROVIDER.port.toString(),
    val security: ImportSecurity = DEFAULT_PROVIDER.security,
    val username: String = "",
    val testing: Boolean = false,
    val starting: Boolean = false,
    /** Result of the last successful connection test. Only valid for its connection key. */
    val probed: ProbeResult? = null,
    val probedKey: String? = null,
    /** Source folder path -> target ("inbox", "new:Name", or null to skip). */
    val folderMap: Map<String, String?> = emptyMap(),
    val actionError: String? = null,
    val cancelling: Boolean = false,
    val retrying: Boolean = false,
    val dismissing: Boolean = false,
    val retryError: String? = null,
    /** One glanceable snackbar line. */
    val message: String? = null,
) {
    val provider: ImportProvider
        get() = ImportProviders.firstOrNull { it.id == providerId } ?: DEFAULT_PROVIDER

    /** Identifies the connection the probe belongs to; a folder list only applies to its own. */
    val connectionKey: String
        get() = "${host.trim()}|${port.toIntOrNull() ?: 0}|${security.wire}|${username.trim()}"

    val probe: ProbeResult?
        get() = probed?.takeIf { probedKey == connectionKey }

    val showWizard: Boolean
        get() = status?.status == ImportJobStatus.IDLE || wizardOpen

    val connectionComplete: Boolean
        get() {
            val parsedPort = port.toIntOrNull() ?: return false
            return host.trim().isNotEmpty() &&
                parsedPort in 1..65535 &&
                username.trim().isNotEmpty()
        }

    val selectedTotals: ImportTotals
        get() = probe?.let { countToImport(it.folders, folderMap) } ?: ImportTotals()
}

class MailboxImportViewModel(
    private val testConnectionUseCase: TestImapConnectionUseCase,
    private val startImportUseCase: StartImapImportUseCase,
    private val getStatusUseCase: GetImapImportStatusUseCase,
    private val cancelImportUseCase: CancelImapImportUseCase,
    private val retryFailedUseCase: RetryFailedImapImportUseCase,
    private val dismissFailuresUseCase: DismissImapImportFailuresUseCase,
    private val mailboxId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(MailboxImportUiState())
    val state: StateFlow<MailboxImportUiState> = _state.asStateFlow()

    // Sensitive values live in memory only, separate from the UI state so a state snapshot/log
    // can never carry them. Cleared after the server takes them over or the wizard closes.
    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _retryPassword = MutableStateFlow("")
    val retryPassword: StateFlow<String> = _retryPassword.asStateFlow()

    private var pollJob: Job? = null
    private var screenActive: Boolean = true

    /**
     * Bumped whenever a newer status is requested or applied. A refresh or poll response that
     * started under an older generation is stale and must not overwrite the newer state.
     */
    private var statusGeneration: Long = 0

    init {
        refreshStatus()
    }

    // -- status & polling -----------------------------------------------------------------------

    fun retry() {
        _state.update { it.copy(loading = true, loadError = null) }
        refreshStatus()
    }

    private fun refreshStatus() {
        val generation = ++statusGeneration
        viewModelScope.launch {
            getStatusUseCase(mailboxId)
                .onSuccess { status ->
                    if (generation == statusGeneration) applyStatus(status)
                }
                .onFailure { t ->
                    if (generation != statusGeneration) return@onFailure
                    val text = failureText(t)
                    _state.update { current ->
                        if (current.status == null) {
                            current.copy(loading = false, loadError = text)
                        } else {
                            current.copy(loading = false, message = text)
                        }
                    }
                }
        }
    }

    private fun applyStatus(status: ImportStatus) {
        _state.update { current ->
            current.copy(
                loading = false,
                loadError = null,
                status = status,
                // A running job owns the screen; never leave the wizard over it.
                wizardOpen = if (status.status == ImportJobStatus.RUNNING) false else current.wizardOpen,
            )
        }
        syncPolling()
    }

    /** The screen came (back) on show: refresh once and resume polling if a job is running. */
    fun onScreenStarted() {
        if (screenActive) {
            syncPolling()
            return
        }
        screenActive = true
        refreshStatus()
        syncPolling()
    }

    /** The screen went away/hidden: stop polling (the server-side import keeps running). */
    fun onScreenStopped() {
        screenActive = false
        stopPolling()
    }

    private fun syncPolling() {
        val running = _state.value.status?.status == ImportJobStatus.RUNNING
        if (!screenActive || !running) {
            stopPolling()
        } else {
            ensurePolling()
        }
    }

    private fun ensurePolling() {
        if (!screenActive) return
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            var delayMs = INITIAL_POLL_DELAY_MS
            var lastFingerprint = statusFingerprint(_state.value.status)
            while (isActive) {
                delay(delayMs)
                val generation = ++statusGeneration
                val result = getStatusUseCase(mailboxId)
                // A newer action or refresh owns the status now; this poll is stale.
                if (generation != statusGeneration) break
                val status = result.getOrNull()
                if (status == null) {
                    delayMs = nextPollDelay(delayMs)
                    continue
                }
                val fingerprint = statusFingerprint(status)
                _state.update { it.copy(status = status, loading = false, loadError = null) }
                if (status.status != ImportJobStatus.RUNNING) break
                delayMs = if (fingerprint != lastFingerprint) {
                    // Progress was made: poll promptly again. A stalled job backs off.
                    INITIAL_POLL_DELAY_MS
                } else {
                    nextPollDelay(delayMs)
                }
                lastFingerprint = fingerprint
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun statusFingerprint(status: ImportStatus?): String {
        if (status == null) return ""
        val counts = status.counts
        return "${status.status.wire}|${status.folderIndex}|${counts.imported}|${counts.skipped}|${counts.failed}|${status.currentFolder}|${status.retry?.attempt}"
    }

    // -- wizard: connection ---------------------------------------------------------------------

    fun selectProvider(id: String) {
        val provider = ImportProviders.firstOrNull { it.id == id } ?: return
        _state.update {
            it.copy(
                providerId = provider.id,
                host = provider.host,
                port = provider.port.toString(),
                security = provider.security,
                probed = null,
                probedKey = null,
                folderMap = emptyMap(),
                actionError = null,
            )
        }
    }

    fun onHostChanged(value: String) = updateConnection { it.copy(host = value) }

    fun onPortChanged(value: String) =
        updateConnection { it.copy(port = value.filter(Char::isDigit).take(5)) }

    fun onSecurityChanged(value: ImportSecurity) = updateConnection { it.copy(security = value) }

    fun onUsernameChanged(value: String) = updateConnection { it.copy(username = value) }

    fun onPasswordChanged(value: String) {
        _password.value = value
        _state.update { if (it.actionError != null) it.copy(actionError = null) else it }
    }

    private inline fun updateConnection(change: (MailboxImportUiState) -> MailboxImportUiState) {
        _state.update { current ->
            change(current).copy(actionError = null)
        }
    }

    fun testConnection() {
        val current = _state.value
        if (current.testing || current.starting) return
        val connection = currentConnection() ?: return
        val key = current.connectionKey
        _state.update { it.copy(testing = true, actionError = null) }
        viewModelScope.launch {
            testConnectionUseCase(mailboxId, connection)
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            testing = false,
                            probed = result,
                            probedKey = key,
                            folderMap = buildFolderMap(result.folders, emptyMap()),
                            actionError = null,
                        )
                    }
                }
                .onFailure { t ->
                    _state.update { it.copy(testing = false, actionError = failureText(t)) }
                }
        }
    }

    /** Back from the folder mapping step to the connection form; keeps the typed fields. */
    fun onWizardBackToConnection() {
        if (_state.value.testing || _state.value.starting) return
        _state.update {
            it.copy(probed = null, probedKey = null, folderMap = emptyMap(), actionError = null)
        }
    }

    fun onFolderTargetChanged(path: String, target: String?) {
        _state.update { it.copy(folderMap = it.folderMap + (path to target)) }
    }

    fun startImport() {
        val current = _state.value
        if (current.starting || current.testing) return
        val probe = current.probe ?: return
        val connection = currentConnection() ?: return
        val folderMap = buildFolderMap(probe.folders, current.folderMap)
        _state.update { it.copy(starting = true, actionError = null) }
        viewModelScope.launch {
            startImportUseCase(mailboxId, connection, folderMap)
                .onSuccess { status ->
                    _password.value = ""
                    statusGeneration++
                    _state.update {
                        it.copy(
                            starting = false,
                            status = status,
                            wizardOpen = false,
                            probed = null,
                            probedKey = null,
                            folderMap = emptyMap(),
                            actionError = null,
                            message = "Import started",
                        )
                    }
                    syncPolling()
                }
                .onFailure { t ->
                    val message = failureText(t)
                    val api = t as? ApiException
                    if (api?.status == 409) {
                        _state.update {
                            it.copy(
                                starting = false,
                                wizardOpen = false,
                                actionError = message,
                                message = message,
                            )
                        }
                        // Another client (or a previous attempt) already has a job running.
                        refreshStatus()
                    } else {
                        _state.update { it.copy(starting = false, actionError = message) }
                    }
                }
        }
    }

    /** Back out of the wizard entirely (only meaningful when there is a previous result). */
    fun onWizardBack() {
        if (_state.value.status?.status == ImportJobStatus.IDLE) return
        _password.value = ""
        _retryPassword.value = ""
        _state.update { resetWizardFields(it).copy(wizardOpen = false, retryError = null) }
    }

    /** "Import more mail" from the result card: starts from a clean wizard. */
    fun openWizard() {
        _password.value = ""
        _retryPassword.value = ""
        _state.update {
            resetWizardFields(it).copy(wizardOpen = true, actionError = null, retryError = null)
        }
    }

    private fun resetWizardFields(state: MailboxImportUiState): MailboxImportUiState =
        state.copy(
            providerId = DEFAULT_PROVIDER_ID,
            host = DEFAULT_PROVIDER.host,
            port = DEFAULT_PROVIDER.port.toString(),
            security = DEFAULT_PROVIDER.security,
            username = "",
            testing = false,
            starting = false,
            probed = null,
            probedKey = null,
            folderMap = emptyMap(),
            actionError = null,
        )

    // -- job controls ---------------------------------------------------------------------------

    fun cancelImport() {
        if (_state.value.cancelling) return
        _state.update { it.copy(cancelling = true) }
        viewModelScope.launch {
            cancelImportUseCase(mailboxId)
                .onSuccess { status ->
                    statusGeneration++
                    _state.update {
                        it.copy(cancelling = false, status = status, message = "Import stopped")
                    }
                    syncPolling()
                }
                .onFailure { t ->
                    _state.update { it.copy(cancelling = false, message = failureText(t)) }
                }
        }
    }

    fun onRetryPasswordChanged(value: String) {
        _retryPassword.value = value
        _state.update { if (it.retryError != null) it.copy(retryError = null) else it }
    }

    fun retryFailed() {
        val current = _state.value
        val password = _retryPassword.value
        if (current.retrying || password.isBlank()) return
        _state.update { it.copy(retrying = true, retryError = null) }
        viewModelScope.launch {
            retryFailedUseCase(mailboxId, password)
                .onSuccess { status ->
                    _retryPassword.value = ""
                    statusGeneration++
                    _state.update {
                        it.copy(
                            retrying = false,
                            retryError = null,
                            status = status,
                            wizardOpen = false,
                            message = "Retrying failed messages",
                        )
                    }
                    syncPolling()
                }
                .onFailure { t ->
                    _state.update { it.copy(retrying = false, retryError = failureText(t)) }
                    if ((t as? ApiException)?.status == 409) refreshStatus()
                }
        }
    }

    fun dismissFailures() {
        if (_state.value.dismissing) return
        _state.update { it.copy(dismissing = true) }
        viewModelScope.launch {
            dismissFailuresUseCase(mailboxId)
                .onSuccess { status ->
                    statusGeneration++
                    _state.update { it.copy(dismissing = false, status = status) }
                    syncPolling()
                }
                .onFailure { t ->
                    _state.update { it.copy(dismissing = false, message = failureText(t)) }
                }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    // -- helpers --------------------------------------------------------------------------------

    private fun currentConnection(): ImapConnection? {
        val current = _state.value
        val parsedPort = current.port.toIntOrNull() ?: return null
        if (parsedPort !in 1..65535) return null
        if (current.host.isBlank() || current.username.isBlank() || _password.value.isBlank()) return null
        return ImapConnection(
            host = current.host.trim(),
            port = parsedPort,
            security = current.security,
            username = current.username.trim(),
            password = _password.value,
        )
    }

    private fun failureText(t: Throwable): String {
        val api = t as? ApiException
        return if (api != null) {
            connectionErrorMessage(api.code, api.message, _state.value.providerId)
        } else {
            t.message?.takeIf { it.isNotBlank() } ?: "Something went wrong."
        }
    }

    override fun onCleared() {
        stopPolling()
        _password.value = ""
        _retryPassword.value = ""
        super.onCleared()
    }

    companion object {
        const val INITIAL_POLL_DELAY_MS: Long = 1_000
        const val MAX_POLL_DELAY_MS: Long = 8_000

        /** Backoff for status polling: grows 1.5x per unchanged poll up to the cap. */
        fun nextPollDelay(currentMs: Long): Long =
            minOf((currentMs * 3) / 2, MAX_POLL_DELAY_MS)
    }
}

private val DEFAULT_PROVIDER: ImportProvider = ImportProviders.first()
private const val DEFAULT_PROVIDER_ID = "gmail"
