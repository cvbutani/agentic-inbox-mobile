package com.sonicstarsolutions.agentic.inbox.platform

import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** iOS icon badge. Uses the badge permission requested with notifications and sets it on main. */
class IosAppBadge(private val permission: NotificationPermission) : AppBadge {
    override suspend fun setCount(count: Int) {
        val value = if (count > 0 && permission.isGranted()) count else 0
        dispatch_async(dispatch_get_main_queue()) {
            UIApplication.sharedApplication.applicationIconBadgeNumber = value.toLong()
        }
    }

    override suspend fun clear() = setCount(0)
}
