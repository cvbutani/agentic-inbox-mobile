package com.sonicstarsolutions.agentic.inbox.platform

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** Counts started activities. Registered by the Application, so a background job sees zero. */
class ForegroundTracker : AppVisibility, Application.ActivityLifecycleCallbacks {
    @Volatile
    private var started = 0

    override val isForeground: Boolean get() = started > 0

    override fun onActivityStarted(activity: Activity) {
        started++
    }

    override fun onActivityStopped(activity: Activity) {
        started--
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** Call once from Application.onCreate, after Koin has started. */
fun Application.trackForeground() {
    registerActivityLifecycleCallbacks(org.koin.mp.KoinPlatform.getKoin().get<ForegroundTracker>())
}
