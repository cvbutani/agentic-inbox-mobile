package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.ui.UiMessage

/**
 * Facts about the installed app that only the platform knows. There is no shared version source:
 * Android sets `versionName` in its Gradle config and iOS in its Info.plist, so each platform
 * reads its own.
 */
interface AppInfo {
    /** The user-visible version, e.g. "1.2.0". Never blank: falls back to [UNKNOWN_VERSION]. */
    val versionName: String

    /** Said next to the notification interval where the system won't honour it; null where it does. */
    val backgroundTimingNote: UiMessage? get() = null

    companion object {
        const val UNKNOWN_VERSION = "dev"
    }
}
