package com.sonicstarsolutions.agentic.inbox

import android.Manifest
import android.app.Activity
import android.content.Intent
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
import com.sonicstarsolutions.agentic.inbox.platform.openFromNotification
import com.sonicstarsolutions.agentic.inbox.platform.openFromShare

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
        // A restored activity still carries the intent it was first launched with.
        if (savedInstanceState == null) {
            openFromNotification(intent)
            openFromShare(this, intent)
        }
        setContent {
            App(onThemeChanged = { ThemeChanged(it) })
        }
    }

    /** A tap or share while the app is already open (the activity is singleInstance). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromNotification(intent)
        openFromShare(this, intent)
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