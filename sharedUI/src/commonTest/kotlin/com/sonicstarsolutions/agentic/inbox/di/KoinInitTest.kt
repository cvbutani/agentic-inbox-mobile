package com.sonicstarsolutions.agentic.inbox.di

import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertSame

/**
 * Koin starts once per process, before any UI, so work with no screen (a background mail check)
 * can resolve the same graph the UI uses.
 */
class KoinInitTest {

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `initKoin starts the global Koin with the platform modules`() {
        initKoin(listOf(module { single { "platform value" } }))

        val koin = assertNotNull(KoinPlatform.getKoinOrNull())
        assertEquals("platform value", koin.get<String>())
    }

    @Test
    fun `a second initKoin returns the running instance instead of throwing`() {
        // Android can call it from Application.onCreate and again from a WorkManager worker
        // in the same process; iOS from app start and a background task.
        val first = initKoin(emptyList())
        val second = initKoin(emptyList())

        assertSame(first, second)
    }

    @Test
    fun `duplicate definitions fail instead of the last module silently winning`() {
        // A bare platform HttpClient once shadowed networkModule's configured one this way.
        assertFails {
            initKoin(
                listOf(
                    module { single { "first" } },
                    module { single { "second" } },
                ),
            )
        }
    }
}
