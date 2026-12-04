package com.sonicstarsolutions.agentic.inbox

import android.Manifest
import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowInsetsControllerCompat
import com.sonicstarsolutions.agentic.inbox.platform.androidNotificationPermission

class AppActivity : ComponentActivity() {
    private val notificationPrompt =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            androidNotificationPermission().onPromptAnswered()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        androidNotificationPermission().attach { notificationPrompt.launch(Manifest.permission.POST_NOTIFICATIONS) }
        setContent {
            App(onThemeChanged = { ThemeChanged(it) })
        }
    }

    override fun onDestroy() {
        androidNotificationPermission().detach()
        super.onDestroy()
    }
}

@Composable
private fun ThemeChanged(isDark: Boolean) {
    val view = LocalView.current
    LaunchedEffect(isDark) {
        val window = (view.context as Activity).window
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = isDark
            isAppearanceLightNavigationBars = isDark
        }
    }
}