package com.sonicstarsolutions.agentic.inbox.platform

/** Whether the operating system lets this app show notifications, and how to ask. */
interface NotificationPermission {
    suspend fun isGranted(): Boolean

    /** Asks the user, if the system still allows asking, and returns the outcome. */
    suspend fun request(): Boolean

    /** The system's notification settings for this app, the only way back after a refusal. */
    fun openSystemSettings()
}
