package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlinx.serialization.Serializable

/**
 * The user's new-mail notification choices. Local to this device, like [SwipeSettings]: not part
 * of any mailbox's server-side settings, which sync to the backend and the web client.
 */
@Serializable
data class NotificationSettings(
    val enabled: Boolean = false,
    val defaultIntervalMinutes: Int = NotificationIntervals.DEFAULT_MINUTES,
    /** Only the mailboxes that differ from the defaults; any other mailbox follows them. */
    val mailboxes: Map<String, MailboxNotificationOverride> = emptyMap(),
) {
    fun isEnabledFor(mailboxId: String): Boolean = enabled && (mailboxes[mailboxId]?.enabled ?: true)

    /** How often [mailboxId] should be checked, never below what background work allows. */
    fun intervalFor(mailboxId: String): Int =
        (mailboxes[mailboxId]?.intervalMinutes ?: defaultIntervalMinutes)
            .coerceAtLeast(NotificationIntervals.MINIMUM_MINUTES)

    fun enabledMailboxes(allMailboxIds: Collection<String>): List<String> = allMailboxIds.filter(::isEnabledFor)

    /** The interval the one background job must run at, or null when there is nothing to check. */
    fun shortestInterval(allMailboxIds: Collection<String>): Int? =
        enabledMailboxes(allMailboxIds).minOfOrNull(::intervalFor)
}

@Serializable
data class MailboxNotificationOverride(
    val enabled: Boolean = true,
    /** Null follows [NotificationSettings.defaultIntervalMinutes]. */
    val intervalMinutes: Int? = null,
)

object NotificationIntervals {
    /** Android's floor for periodic background work. */
    const val MINIMUM_MINUTES = 15
    const val DEFAULT_MINUTES = 30
    val choices: List<Int> = listOf(15, 30, 60, 120, 240)
}
