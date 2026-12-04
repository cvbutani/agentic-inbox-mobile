package com.sonicstarsolutions.agentic.inbox.navigation

import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Carries a tapped notification from the platform to the navigation host. It is held until the
 * app can show it, which on a cold start is after the splash screen.
 */
class NotificationRouter {
    private val _pending = MutableStateFlow<MailTarget?>(null)
    val pending: StateFlow<MailTarget?> = _pending.asStateFlow()

    fun open(target: MailTarget) {
        _pending.value = target
    }

    fun consume() {
        _pending.value = null
    }
}
