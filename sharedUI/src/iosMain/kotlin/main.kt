import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import com.sonicstarsolutions.agentic.inbox.App
import com.sonicstarsolutions.agentic.inbox.di.initKoin
import com.sonicstarsolutions.agentic.inbox.di.platformSettingsDataStoreModule
import platform.UIKit.UIApplication
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIViewController
import platform.UIKit.setStatusBarStyle

/**
 * Starts Koin for the whole process. Swift calls this from the app's `init`, before any UI and
 * before a background task can run. (Not named `initKoin…`: Kotlin/Native would export an
 * `init`-prefixed function to Swift as `doInit…`.)
 */
fun setUpKoin() {
    initKoin(listOf(platformSettingsDataStoreModule))
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    App(onThemeChanged = { ThemeChanged(it) })
}

@Composable
private fun ThemeChanged(isDark: Boolean) {
    LaunchedEffect(isDark) {
        UIApplication.sharedApplication.setStatusBarStyle(
            if (isDark) UIStatusBarStyleDarkContent else UIStatusBarStyleLightContent
        )
    }
}
