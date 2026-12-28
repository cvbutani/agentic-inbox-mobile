package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.platform.AppBadge
import com.sonicstarsolutions.agentic.inbox.platform.NewMailNotifier
import com.sonicstarsolutions.agentic.inbox.platform.NewMailScheduler

/** Ends background checks and drops everything they remembered, as on sign-out. */
class StopNewMailChecksUseCase(
    private val scheduler: NewMailScheduler,
    private val state: NewMailStateRepository,
    private val notifier: NewMailNotifier,
    private val badge: AppBadge,
) {
    suspend operator fun invoke() {
        scheduler.cancel()
        state.clear()
        notifier.clearAll()
        badge.clear()
    }
}
