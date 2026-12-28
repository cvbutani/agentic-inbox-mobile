package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.repository.MailboxRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.platform.AppBadge
import com.sonicstarsolutions.agentic.inbox.platform.NewMailScheduler

/** Brings the background schedule in line with the settings. Call after any change to them. */
class RefreshNewMailChecksUseCase(
    private val settings: NotificationSettingsRepository,
    private val mailboxes: MailboxRepository,
    private val scheduler: NewMailScheduler,
    private val badge: AppBadge,
) {
    /** Pass [knownMailboxIds] when the list is already at hand, to save a request. */
    suspend operator fun invoke(knownMailboxIds: List<String>? = null) {
        val config = settings.current()
        if (!config.enabled) {
            scheduler.cancel()
            badge.clear()
            return
        }
        // Without the list nothing is known, so whatever is scheduled stays.
        val ids = knownMailboxIds ?: mailboxes.getMailboxes().getOrNull()?.map { it.id } ?: return
        val interval = config.shortestInterval(ids)
        if (interval == null) {
            scheduler.cancel()
            badge.clear()
        } else {
            scheduler.schedule(interval)
        }
    }
}
