package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshNewMailChecksUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MailboxNotificationsUiState(
    /** False while notifications are off for the whole app. */
    val available: Boolean = false,
    val enabled: Boolean = true,
    /** Null follows the app's default. */
    val intervalMinutes: Int? = null,
    val defaultIntervalMinutes: Int = NotificationIntervals.DEFAULT_MINUTES,
)

/**
 * One mailbox's own notification choice. It stays on this device and applies at once, unlike the
 * rest of that mailbox's settings, which live on the server behind Save.
 */
class MailboxNotificationsViewModel(
    private val repository: NotificationSettingsRepository,
    private val refreshChecks: RefreshNewMailChecksUseCase,
    private val mailboxId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(MailboxNotificationsUiState())
    val state: StateFlow<MailboxNotificationsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.settings.collect { settings ->
                val own = settings.mailboxes[mailboxId]
                _state.value = MailboxNotificationsUiState(
                    available = settings.enabled,
                    enabled = own?.enabled ?: true,
                    intervalMinutes = own?.intervalMinutes,
                    defaultIntervalMinutes = settings.defaultIntervalMinutes,
                )
            }
        }
    }

    fun onEnabledChanged(enabled: Boolean) {
        viewModelScope.launch {
            repository.setMailboxEnabled(mailboxId, enabled)
            refreshChecks(forgottenMailboxIds = if (enabled) emptyList() else listOf(mailboxId))
        }
    }

    /** Null puts this mailbox back on the app's default. */
    fun onIntervalChosen(minutes: Int?) {
        viewModelScope.launch {
            repository.setMailboxInterval(mailboxId, minutes)
            refreshChecks()
        }
    }
}
