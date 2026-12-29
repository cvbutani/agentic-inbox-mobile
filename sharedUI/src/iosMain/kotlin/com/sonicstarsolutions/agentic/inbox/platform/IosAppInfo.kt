package com.sonicstarsolutions.agentic.inbox.platform

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.ios_background_timing_note
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import platform.Foundation.NSBundle

/** Reads `CFBundleShortVersionString` from the app's Info.plist. */
class IosAppInfo : AppInfo {
    override val versionName: String =
        (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
            ?.takeIf { it.isNotBlank() }
            ?: AppInfo.UNKNOWN_VERSION

    override val backgroundTimingNote: UiMessage =
        UiMessage.Resource(Res.string.ios_background_timing_note)
}
