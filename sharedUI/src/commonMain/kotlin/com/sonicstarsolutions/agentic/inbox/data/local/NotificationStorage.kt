package com.sonicstarsolutions.agentic.inbox.data.local

import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailState
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import eu.anifantakis.lib.ksafe.KSafe

/** The persistence seam for [NotificationSettings] — KSafe in production, in memory in tests. */
interface NotificationSettingsStorage {
    suspend fun read(): NotificationSettings
    suspend fun write(settings: NotificationSettings)
}

class KSafeNotificationSettingsStorage(private val ksafe: KSafe) : NotificationSettingsStorage {
    companion object {
        private const val KEY_NOTIFICATION_SETTINGS = "notification_settings"
    }

    override suspend fun read(): NotificationSettings = ksafe.get(KEY_NOTIFICATION_SETTINGS, NotificationSettings())

    override suspend fun write(settings: NotificationSettings) = ksafe.put(KEY_NOTIFICATION_SETTINGS, settings)
}

/** The persistence seam for [NewMailState]. */
interface NewMailStateStorage {
    suspend fun read(): NewMailState
    suspend fun write(state: NewMailState)
}

class KSafeNewMailStateStorage(private val ksafe: KSafe) : NewMailStateStorage {
    companion object {
        private const val KEY_NEW_MAIL_STATE = "new_mail_state"
    }

    override suspend fun read(): NewMailState = ksafe.get(KEY_NEW_MAIL_STATE, NewMailState())

    override suspend fun write(state: NewMailState) = ksafe.put(KEY_NEW_MAIL_STATE, state)
}
