package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.platform.NotificationPermission

/** [granted] is what the OS currently allows; asking sets it to [grantOnRequest]. */
class FakeNotificationPermission(
    var granted: Boolean = false,
    var grantOnRequest: Boolean = true,
) : NotificationPermission {
    var requests = 0
    var settingsOpened = 0

    override suspend fun isGranted(): Boolean = granted

    override suspend fun request(): Boolean {
        requests++
        granted = grantOnRequest
        return granted
    }

    override fun openSystemSettings() {
        settingsOpened++
    }
}
