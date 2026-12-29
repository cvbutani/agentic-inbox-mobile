package com.sonicstarsolutions.agentic.inbox.ui.scheduled

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.scheduled_cancel_failed
import agentic_inbox.sharedui.generated.resources.scheduled_cancelled
import agentic_inbox.sharedui.generated.resources.scheduled_load_error
import com.sonicstarsolutions.agentic.inbox.domain.model.ScheduledEmail
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.ui.toUiMessage
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CancelScheduledEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetScheduledEmailsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ObserveLiveUpdatesUseCase
import com.sonicstarsolutions.agentic.inbox.domain.model.LiveScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScheduledUiState(
    val loading: Boolean = true,
    /** Set when the first load failed - replaces the screen with an error and Retry. */
    val loadError: UiMessage? = null,
    val items: List<ScheduledEmail> = emptyList(),
    /** One glanceable snackbar line: a cancel's result or a refresh failure. */
    val message: UiMessage? = null,
)

/** The messages waiting on the server to be sent later, with the ability to cancel each. */
class ScheduledViewModel(
    private val getScheduled: GetScheduledEmailsUseCase,
    private val cancelScheduled: CancelScheduledEmailUseCase,
    private val observeLiveUpdates: ObserveLiveUpdatesUseCase,
    private val mailboxId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(ScheduledUiState())
    val state: StateFlow<ScheduledUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun retry() {
        _state.update { it.copy(loading = true, loadError = null) }
        load()
    }

    /** Reloads without blanking the list, so a pull-to-refresh or a returning screen doesn't flash. */
    fun refresh() = load()

    private fun load() {
        viewModelScope.launch {
            getScheduled(mailboxId)
                .onSuccess { list -> _state.update { it.copy(loading = false, loadError = null, items = list) } }
                .onFailure { t ->
                    val text = t.toUiMessage(Res.string.scheduled_load_error)
                    // With rows already on screen a failed refresh is only worth a snackbar.
                    _state.update { if (it.items.isEmpty()) it.copy(loading = false, loadError = text) else it.copy(loading = false, message = text) }
                }
        }
    }

    fun cancel(item: ScheduledEmail) {
        viewModelScope.launch {
            cancelScheduled(mailboxId, item.id)
                .onSuccess {
                    _state.update {
                        it.copy(
                            items = it.items.filterNot { row -> row.id == item.id },
                            message = UiMessage.Resource(Res.string.scheduled_cancelled),
                        )
                    }
                }
                .onFailure { t ->
                    _state.update { it.copy(message = t.toUiMessage(Res.string.scheduled_cancel_failed)) }
                    // Usually because it just started sending — show where it really stands.
                    load()
                }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /**
     * Keeps the queue current while the screen is on show: reloads whenever the server says the
     * scheduled queue changed (a message was sent, failed, or cancelled elsewhere). Runs until
     * cancelled, so the screen ties it to its lifecycle and the socket closes when it is hidden.
     */
    @OptIn(FlowPreview::class)
    suspend fun keepLive() {
        observeLiveUpdates(mailboxId)
            .filter { it == LiveScope.SCHEDULED || it == LiveScope.ALL }
            .debounce(LIVE_DEBOUNCE_MILLIS)
            .collect { refresh() }
    }

    companion object {
        /** Notices tend to arrive in bursts; one reload per burst is plenty. */
        const val LIVE_DEBOUNCE_MILLIS: Long = 400
    }
}
