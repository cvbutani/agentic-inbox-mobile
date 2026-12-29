package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.repository.MailboxRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.platform.NewMailScheduler

/**
 * Brings the background schedule and badge in line with the settings. Call after any change to
 * them. Pass [forgottenMailboxIds] when a mailbox was disabled or deleted so its remembered
 * unread count cannot keep inflating the badge while other mailboxes stay enabled.
 */
class RefreshNewMailChecksUseCase(
    private val settings: NotificationSettingsRepository,
    private val mailboxes: MailboxRepository,
    private val state: NewMailStateRepository,
    private val scheduler: NewMailScheduler,
    private val refreshBadge: RefreshAppBadgeUseCase,
) {
    /** Pass [knownMailboxIds] when the list is already at hand, to save a request. */
    suspend operator fun invoke(
        knownMailboxIds: List<String>? = null,
        forgottenMailboxIds: List<String> = emptyList(),
    ) {
        forgottenMailboxIds.forEach { state.forget(it) }
        val config = settings.current()
        if (!config.enabled) {
            scheduler.cancel()
            refreshBadge()
            return
        }
        // Without the list nothing is known, so whatever is scheduled stays.
        val ids = knownMailboxIds ?: mailboxes.getMailboxes().getOrNull()?.map { it.id }
        if (ids == null) {
            refreshBadge()
            return
        }
        val interval = config.shortestInterval(ids)
        if (interval == null) {
            scheduler.cancel()
        } else {
            scheduler.schedule(interval)
        }
        refreshBadge()
    }
}
