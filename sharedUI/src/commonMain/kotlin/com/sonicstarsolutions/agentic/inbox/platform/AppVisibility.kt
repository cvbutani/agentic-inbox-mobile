package com.sonicstarsolutions.agentic.inbox.platform

/** Whether a screen of the app is on show, as opposed to the process running a background job. */
interface AppVisibility {
    val isForeground: Boolean
}
