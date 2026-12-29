package com.sonicstarsolutions.agentic.inbox.ui.settings

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.interval_hours
import agentic_inbox.sharedui.generated.resources.interval_minutes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailState
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.domain.model.QuietHours
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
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
    val timingNote: UiMessage? = null,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartMinute: Int = QuietHours.DEFAULT_START_MINUTE,
    val quietHoursEndMinute: Int = QuietHours.DEFAULT_END_MINUTE,
    /** Background checks keep failing to authenticate; shown as a quiet notice. */
    val signInProblem: Boolean = false,
)

/** The app-wide notification switch and default interval. Device preferences: each change applies
 * and reschedules at once. */
class NotificationSettingsViewModel(
    private val repository: NotificationSettingsRepository,
    private val permission: NotificationPermission,
    private val refreshChecks: RefreshNewMailChecksUseCase,
    private val newMailState: NewMailStateRepository,
    appInfo: AppInfo,
) : ViewModel() {

    private val _state = MutableStateFlow(NotificationsUiState(timingNote = appInfo.backgroundTimingNote))
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    private var toggling: Job? = null

    init {
        viewModelScope.launch {
            repository.settings.collect { settings ->
                _state.update {
                    it.copy(
                        enabled = settings.enabled,
                        defaultIntervalMinutes = settings.defaultIntervalMinutes,
                        quietHoursEnabled = settings.quietHours.enabled,
                        quietHoursStartMinute = settings.quietHours.startMinute,
                        quietHoursEndMinute = settings.quietHours.endMinute,
                    )
                }
            }
        }
        refreshSignInProblem()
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

    fun onQuietHoursEnabledChanged(enabled: Boolean) {
        viewModelScope.launch { repository.setQuietHoursEnabled(enabled) }
    }

    fun onQuietHoursStartChanged(minuteOfDay: Int) {
        viewModelScope.launch { repository.setQuietHoursStart(minuteOfDay) }
    }

    fun onQuietHoursEndChanged(minuteOfDay: Int) {
        viewModelScope.launch { repository.setQuietHoursEnd(minuteOfDay) }
    }

    /** The permission can change in system settings while the app is in the background. */
    fun onScreenShown() {
        viewModelScope.launch {
            val granted = permission.isGranted()
            val wanted = repository.current().enabled
            _state.update { it.copy(blockedBySystem = !granted && (wanted || it.blockedBySystem)) }
            refreshSignInProblem()
        }
    }

    fun onOpenSystemSettings() = permission.openSystemSettings()

    private fun refreshSignInProblem() {
        viewModelScope.launch {
            val failures = newMailState.authFailureCount()
            _state.update { it.copy(signInProblem = failures >= NewMailState.AUTH_FAILURE_NOTICE_THRESHOLD) }
        }
    }
}

/** "15 minutes", "1 hour", "2 hours" - pluralized and resolved in the UI. */
fun intervalLabel(minutes: Int): UiMessage = when {
    minutes < 60 || minutes % 60 != 0 ->
        UiMessage.Plural(Res.plurals.interval_minutes, minutes, listOf(minutes))
    else -> {
        val hours = minutes / 60
        UiMessage.Plural(Res.plurals.interval_hours, hours, listOf(hours))
    }
}
