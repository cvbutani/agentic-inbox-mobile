package com.sonicstarsolutions.agentic.inbox.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CompletableDeferred
import org.koin.mp.KoinPlatform

/**
 * The system prompt can only be launched by an activity, so the activity lends it here with
 * [attach] and reports back with [onPromptAnswered].
 */
class AndroidNotificationPermission(private val context: Context) : NotificationPermission {
    private var launchPrompt: (() -> Unit)? = null
    private var pending: CompletableDeferred<Unit>? = null

    fun attach(launch: () -> Unit) {
        launchPrompt = launch
    }

    fun detach() {
        launchPrompt = null
        onPromptAnswered()
    }

    fun onPromptAnswered() {
        pending?.complete(Unit)
        pending = null
    }

    override suspend fun isGranted(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    override suspend fun request(): Boolean {
        if (isGranted()) return true
        val launch = launchPrompt
        // Before Android 13 there is no prompt; only system settings can turn them back on.
        if (launch != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val answered = CompletableDeferred<Unit>()
            pending = answered
            launch()
            answered.await()
        }
        return isGranted()
    }

    override fun openSystemSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** The instance the app's activity attaches its permission prompt to. */
fun androidNotificationPermission(): AndroidNotificationPermission = KoinPlatform.getKoin().get()
