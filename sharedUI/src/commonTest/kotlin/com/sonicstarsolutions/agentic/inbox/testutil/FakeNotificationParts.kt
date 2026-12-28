package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.data.local.NewMailStateStorage
import com.sonicstarsolutions.agentic.inbox.data.local.NotificationSettingsStorage
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailState
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.platform.AppBadge
import com.sonicstarsolutions.agentic.inbox.platform.NewMailNotifier
import com.sonicstarsolutions.agentic.inbox.platform.NewMailScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-memory [NotificationSettingsStorage]; [writes] records every saved value. */
class InMemoryNotificationSettingsStorage(
    var stored: NotificationSettings = NotificationSettings(),
) : NotificationSettingsStorage {
    val writes = mutableListOf<NotificationSettings>()

    override suspend fun read(): NotificationSettings = stored

    override suspend fun write(settings: NotificationSettings) {
        writes += settings
        stored = settings
    }
}

/** In-memory [NewMailStateStorage]. */
class InMemoryNewMailStateStorage(var stored: NewMailState = NewMailState()) : NewMailStateStorage {
    override suspend fun read(): NewMailState = stored

    override suspend fun write(state: NewMailState) {
        stored = state
    }
}

/** A settings repository tests can set directly: [current] returns whatever [value] holds. */
class FakeNotificationSettingsRepository(
    value: NotificationSettings = NotificationSettings(),
) : NotificationSettingsRepository {
    private val _settings = MutableStateFlow(value)
    override val settings: StateFlow<NotificationSettings> = _settings.asStateFlow()

    var value: NotificationSettings
        get() = _settings.value
        set(new) {
            _settings.value = new
        }

    override suspend fun current(): NotificationSettings = value
    override suspend fun setEnabled(enabled: Boolean) { value = value.copy(enabled = enabled) }
    override suspend fun setDefaultInterval(minutes: Int) { value = value.copy(defaultIntervalMinutes = minutes) }
    override suspend fun setMailboxEnabled(mailboxId: String, enabled: Boolean) = Unit
    override suspend fun setMailboxInterval(mailboxId: String, minutes: Int?) = Unit
    override suspend fun forgetMailbox(mailboxId: String) = Unit
    override suspend fun setQuietHoursEnabled(enabled: Boolean) {
        value = value.copy(quietHours = value.quietHours.copy(enabled = enabled).normalized())
    }
    override suspend fun setQuietHoursStart(minuteOfDay: Int) {
        value = value.copy(quietHours = value.quietHours.copy(startMinute = minuteOfDay).normalized())
    }
    override suspend fun setQuietHoursEnd(minuteOfDay: Int) {
        value = value.copy(quietHours = value.quietHours.copy(endMinute = minuteOfDay).normalized())
    }
}

class FakeNewMailNotifier : NewMailNotifier {
    val batches = mutableListOf<NewMailBatch>()
    val clearedMailboxes = mutableListOf<String>()
    val dismissed = mutableListOf<Pair<String, String>>()
    var clearAllCalls = 0

    /** When set, [notify] throws it — for the "notification could not be shown" path. */
    var failWith: Throwable? = null

    override suspend fun notify(batch: NewMailBatch) {
        failWith?.let { throw it }
        batches += batch
    }

    override fun clear(mailboxId: String) {
        clearedMailboxes += mailboxId
    }

    override fun dismiss(mailboxId: String, emailId: String) {
        dismissed += mailboxId to emailId
    }

    override fun clearAll() {
        clearAllCalls++
    }
}

class FakeNewMailScheduler : NewMailScheduler {
    /** Every call in order: `schedule(30)` or `cancel()`. */
    val calls = mutableListOf<String>()

    override fun schedule(intervalMinutes: Int) {
        calls += "schedule($intervalMinutes)"
    }

    override fun cancel() {
        calls += "cancel()"
    }
}

/** Records what the icon badge was last set to. */
class FakeAppBadge : AppBadge {
    /** Every setCount in order; clear() records a 0. */
    val calls = mutableListOf<Int>()
    val count: Int? get() = calls.lastOrNull()

    override suspend fun setCount(count: Int) {
        calls += count
    }

    override suspend fun clear() {
        calls += 0
    }
}
