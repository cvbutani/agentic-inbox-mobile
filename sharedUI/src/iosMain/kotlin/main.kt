import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import com.sonicstarsolutions.agentic.inbox.App
import com.sonicstarsolutions.agentic.inbox.di.initKoin
import com.sonicstarsolutions.agentic.inbox.di.platformSettingsDataStoreModule
import com.sonicstarsolutions.agentic.inbox.platform.ingestPendingShare
import com.sonicstarsolutions.agentic.inbox.platform.ingestShareUrl
import com.sonicstarsolutions.agentic.inbox.platform.setUpBackgroundMail
import platform.UIKit.UIApplication
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIViewController
import platform.UIKit.setStatusBarStyle

/**
 * Starts Koin for the whole process and registers for background mail checks. Swift calls this
 * once from the app's `init`, before any UI and before the launch finishes. (Not named
 * `initKoin…`: Kotlin/Native would export an `init`-prefixed function to Swift as `doInit…`.)
 */
fun setUpKoin() {
    initKoin(listOf(platformSettingsDataStoreModule))
    setUpBackgroundMail()
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    App(onThemeChanged = { ThemeChanged(it) })
}

/** Handles `agenticinbox://compose?...` URLs forwarded by SwiftUI's `onOpenURL`. */
fun handleShareUrl(url: String) {
    ingestShareUrl(url)
}

/**
 * Picks up a share the extension left in the App Group container when `extensionContext.open`
 * failed, and cleans up orphaned share sessions. Called when the app becomes active.
 */
fun checkPendingShare() {
    ingestPendingShare()
}

@Composable
private fun ThemeChanged(isDark: Boolean) {
    LaunchedEffect(isDark) {
        UIApplication.sharedApplication.setStatusBarStyle(
            if (isDark) UIStatusBarStyleDarkContent else UIStatusBarStyleLightContent
        )
    }
}
