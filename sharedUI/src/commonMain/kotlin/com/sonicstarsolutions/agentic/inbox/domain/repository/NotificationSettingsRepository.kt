package com.sonicstarsolutions.agentic.inbox.domain.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import kotlinx.coroutines.flow.StateFlow

interface NotificationSettingsRepository {
    val settings: StateFlow<NotificationSettings>

    /** The persisted value, for callers such as a background check that cannot wait on [settings]
     * to hydrate. */
    suspend fun current(): NotificationSettings

    suspend fun setEnabled(enabled: Boolean)
    suspend fun setDefaultInterval(minutes: Int)
    suspend fun setMailboxEnabled(mailboxId: String, enabled: Boolean)

    /** Null puts the mailbox back on the default interval. */
    suspend fun setMailboxInterval(mailboxId: String, minutes: Int?)

    suspend fun forgetMailbox(mailboxId: String)

    suspend fun setQuietHoursEnabled(enabled: Boolean)

    /** Minutes since midnight, clamped to a valid time of day. */
    suspend fun setQuietHoursStart(minuteOfDay: Int)

    /** Minutes since midnight, clamped to a valid time of day. */
    suspend fun setQuietHoursEnd(minuteOfDay: Int)
}
