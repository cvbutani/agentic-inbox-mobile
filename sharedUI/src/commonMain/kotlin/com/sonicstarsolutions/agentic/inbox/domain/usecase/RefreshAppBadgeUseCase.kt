package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.platform.AppBadge

/**
 * Mirrors the unread mail count of the mailboxes the user follows onto the app icon.
 * The count is the sum of what the last checks saw in each enabled mailbox's Inbox; opening
 * the Inbox or taking an action from a notification adjusts it before this runs.
 */
class RefreshAppBadgeUseCase(
    private val settings: NotificationSettingsRepository,
    private val state: NewMailStateRepository,
    private val badge: AppBadge,
) {
    suspend operator fun invoke() {
        val config = settings.current()
        if (!config.enabled) {
            badge.clear()
            return
        }
        val total = state.unreadCounts()
            .filterKeys(config::isEnabledFor)
            .values
            .sum()
        if (total > 0) badge.setCount(total) else badge.clear()
    }
}
