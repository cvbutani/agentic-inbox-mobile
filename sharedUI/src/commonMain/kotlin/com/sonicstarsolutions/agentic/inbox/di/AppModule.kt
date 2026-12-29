package com.sonicstarsolutions.agentic.inbox.di

import com.sonicstarsolutions.agentic.inbox.data.local.KSafeSharePayloadStore
import com.sonicstarsolutions.agentic.inbox.data.local.SharePayloadStore
import com.sonicstarsolutions.agentic.inbox.navigation.NotificationRouter
import com.sonicstarsolutions.agentic.inbox.navigation.ShareRouter
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

private val coreModule = module {
    singleOf(::NotificationRouter)
    single<SharePayloadStore> { KSafeSharePayloadStore(get<KSafe>()) }
    single { ShareRouter(store = get<SharePayloadStore>(), scope = get<CoroutineScope>()) }
    singleOf(::Greeter)
    // KSafe() has no commonMain constructor — each platform's factory (context needs vary)
    // is registered by that platform's own module (see androidMain/iosMain PlatformModule.kt).

    // Application-lifetime scope for work that must finish even as the screen that started it
    // goes away — currently just the composer's draft autosave (see ComposeViewModel). Not tied
    // to any ViewModel, and never cancelled. SupervisorJob so one failure can't take down the
    // rest of the app's background work.
    single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
}

// SCREENSHOT-ONLY: repositoryModule swapped for demoRepositoryModule (see DemoDataModule.kt) so
// store screenshots show fictional example.com data instead of a real mailbox. Revert both this
// line and DemoDataModule.kt before committing — `git checkout` this file and delete that one.
val commonModules = listOf(
    coreModule,
    networkModule,
    databaseModule,
    repositoryModule,
    useCaseModule,
    viewModelModule,
)

class Greeter {
    fun greeting(): String = "Agentic Inbox — Koin is wired up"
}
