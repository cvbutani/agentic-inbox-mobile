package com.sonicstarsolutions.agentic.inbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ProcessOutboxUseCase
import com.sonicstarsolutions.agentic.inbox.navigation.AppNavHost
import com.sonicstarsolutions.agentic.inbox.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.koin.compose.koinInject

/**
 * The app's root composable. Koin must already be running: each platform starts it with
 * [com.sonicstarsolutions.agentic.inbox.di.initKoin] before showing any UI.
 */
@Composable
fun App(
    onThemeChanged: @Composable (isDark: Boolean) -> Unit = {},
) {
    AppTheme(onThemeChanged = onThemeChanged) {
        OutboxAutoRetry()
        AppNavHost()
    }
}

/**
 * Retries queued sends while the app is alive. Each item keeps its original Idempotency-Key, so
 * retrying after connectivity returns cannot deliver the same message twice.
 */
@Composable
private fun OutboxAutoRetry() {
    val processOutbox = koinInject<ProcessOutboxUseCase>()
    LaunchedEffect(processOutbox) {
        while (isActive) {
            processOutbox.processAll()
            delay(ProcessOutboxUseCase.AUTO_RETRY_INTERVAL_MILLIS)
        }
    }
}
