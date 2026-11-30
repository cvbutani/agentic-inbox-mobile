package com.sonicstarsolutions.agentic.inbox.di

import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.mp.KoinPlatform

/**
 * Starts the app's Koin graph once per process, before any UI. Android calls it from
 * `AgenticInboxApplication.onCreate`, iOS from the SwiftUI app's `init`. Starting it here
 * rather than in a composable lets work with no screen (a background mail check) resolve the same
 * graph. Compose's `koinInject` / `koinViewModel` fall back to this global instance.
 *
 * Calling it again returns the running instance, so a background entry point can call it safely
 * whether or not the app already started Koin.
 */
fun initKoin(platformModules: List<Module>): Koin {
    KoinPlatform.getKoinOrNull()?.let { return it }
    return startKoin {
        // Fail fast on duplicate definitions. Koin's default silently lets the last-loaded
        // module win — which once let a bare platform HttpClient shadow networkModule's
        // configured one (no defaultRequest URL -> every request went to localhost).
        allowOverride(false)
        modules(commonModules + platformModules)
    }.koin
}
