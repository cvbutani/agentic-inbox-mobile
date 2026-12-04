package com.sonicstarsolutions.agentic.inbox.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshNewMailChecksUseCase
import com.sonicstarsolutions.agentic.inbox.platform.AppInfo
import com.sonicstarsolutions.agentic.inbox.platform.NotificationPermission
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotificationsUiState(
    val enabled: Boolean = false,
    val defaultIntervalMinutes: Int = NotificationIntervals.DEFAULT_MINUTES,
    /** The user wants notifications but the system won't show them. */
    val blockedBySystem: Boolean = false,
    val timingNote: String? = null,
)

/** The app-wide notification switch and default interval. Device preferences: each change applies
 * and reschedules at once. */
class NotificationSettingsViewModel(
    private val repository: NotificationSettingsRepository,
    private val permission: NotificationPermission,
    private val refreshChecks: RefreshNewMailChecksUseCase,
    appInfo: AppInfo,
) : ViewModel() {

    private val _state = MutableStateFlow(NotificationsUiState(timingNote = appInfo.backgroundTimingNote))
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    private var toggling: Job? = null

    init {
        viewModelScope.launch {
            repository.settings.collect { settings ->
                _state.update {
                    it.copy(enabled = settings.enabled, defaultIntervalMinutes = settings.defaultIntervalMinutes)
                }
            }
        }
    }

    fun onEnabledChanged(wanted: Boolean) {
        // A second tap while the system prompt is up must not ask again.
        if (toggling?.isActive == true) return
        toggling = viewModelScope.launch {
            if (wanted && !(permission.isGranted() || permission.request())) {
                _state.update { it.copy(blockedBySystem = true) }
                return@launch
            }
            _state.update { it.copy(blockedBySystem = false) }
            repository.setEnabled(wanted)
            refreshChecks()
        }
    }

    fun onDefaultIntervalChosen(minutes: Int) {
        viewModelScope.launch {
            repository.setDefaultInterval(minutes)
            refreshChecks()
        }
    }

    /** The permission can change in system settings while the app is in the background. */
    fun onScreenShown() {
        viewModelScope.launch {
            val granted = permission.isGranted()
            val wanted = repository.current().enabled
            _state.update { it.copy(blockedBySystem = !granted && (wanted || it.blockedBySystem)) }
        }
    }

    fun onOpenSystemSettings() = permission.openSystemSettings()
}

/** "15 minutes", "1 hour", "2 hours". */
fun intervalLabel(minutes: Int): String = when {
    minutes < 60 || minutes % 60 != 0 -> "$minutes minutes"
    minutes == 60 -> "1 hour"
    else -> "${minutes / 60} hours"
}
