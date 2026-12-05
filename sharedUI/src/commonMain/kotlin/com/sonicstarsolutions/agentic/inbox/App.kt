package com.sonicstarsolutions.agentic.inbox

import androidx.compose.runtime.Composable
import com.sonicstarsolutions.agentic.inbox.navigation.AppNavHost
import com.sonicstarsolutions.agentic.inbox.theme.AppTheme

/**
 * The app's root composable. Koin must already be running: each platform starts it with
 * [com.sonicstarsolutions.agentic.inbox.di.initKoin] before showing any UI.
 */
@Composable
fun App(
    onThemeChanged: @Composable (isDark: Boolean) -> Unit = {},
) {
    AppTheme(onThemeChanged = onThemeChanged) {
        AppNavHost()
    }
}
