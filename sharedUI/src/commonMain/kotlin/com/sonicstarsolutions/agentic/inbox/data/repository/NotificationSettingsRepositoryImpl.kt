package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.local.NotificationSettingsStorage
import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxNotificationOverride
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NotificationSettingsRepositoryImpl(
    private val storage: NotificationSettingsStorage,
    scope: CoroutineScope,
) : NotificationSettingsRepository {

    private val _settings = MutableStateFlow(NotificationSettings())
    override val settings: StateFlow<NotificationSettings> = _settings.asStateFlow()
    private val writes = Mutex()

    init {
        // Self-hydrating, like SwipeSettingsRepositoryImpl.
        scope.launch { _settings.compareAndSet(NotificationSettings(), storage.read()) }
    }

    override suspend fun current(): NotificationSettings = storage.read()

    override suspend fun setEnabled(enabled: Boolean) = change { it.copy(enabled = enabled) }

    override suspend fun setDefaultInterval(minutes: Int) = change { it.copy(defaultIntervalMinutes = minutes) }

    override suspend fun setMailboxEnabled(mailboxId: String, enabled: Boolean) =
        changeMailbox(mailboxId) { it.copy(enabled = enabled) }

    override suspend fun setMailboxInterval(mailboxId: String, minutes: Int?) =
        changeMailbox(mailboxId) { it.copy(intervalMinutes = minutes) }

    override suspend fun forgetMailbox(mailboxId: String) = change { it.copy(mailboxes = it.mailboxes - mailboxId) }

    override suspend fun setQuietHoursEnabled(enabled: Boolean) =
        change { it.copy(quietHours = it.quietHours.copy(enabled = enabled).normalized()) }

    override suspend fun setQuietHoursStart(minuteOfDay: Int) =
        change { it.copy(quietHours = it.quietHours.copy(startMinute = minuteOfDay).normalized()) }

    override suspend fun setQuietHoursEnd(minuteOfDay: Int) =
        change { it.copy(quietHours = it.quietHours.copy(endMinute = minuteOfDay).normalized()) }

    private suspend fun changeMailbox(
        mailboxId: String,
        transform: (MailboxNotificationOverride) -> MailboxNotificationOverride,
    ) = change { settings ->
        val updated = transform(settings.mailboxes[mailboxId] ?: MailboxNotificationOverride())
        // An override that says nothing the defaults don't is dropped.
        val mailboxes = if (updated == MailboxNotificationOverride()) {
            settings.mailboxes - mailboxId
        } else {
            settings.mailboxes + (mailboxId to updated)
        }
        settings.copy(mailboxes = mailboxes)
    }

    /** Changes build on what is persisted, so one made before hydration can't wipe the rest. */
    private suspend fun change(transform: (NotificationSettings) -> NotificationSettings) = writes.withLock {
        val updated = transform(storage.read())
        _settings.value = updated
        storage.write(updated)
    }
}
