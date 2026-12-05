package com.sonicstarsolutions.agentic.inbox

import android.app.Application
import com.sonicstarsolutions.agentic.inbox.di.initKoin
import com.sonicstarsolutions.agentic.inbox.di.platformModule
import com.sonicstarsolutions.agentic.inbox.platform.trackForeground

/** Starts Koin for the whole process, so background work can use it as well as the UI. */
class AgenticInboxApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin(listOf(platformModule(this, R.drawable.ic_stat_mail)))
        trackForeground()
    }
}
