package com.sonicstarsolutions.agentic.inbox.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sonicstarsolutions.agentic.inbox.domain.usecase.HandleNewMailActionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform

/**
 * Runs Archive / Mark as read from a notification without opening the app. Manifest-registered
 * and exported=false, so it works while the app is backgrounded or swiped away. Koin is already
 * started by the Application before any receiver runs.
 *
 * On failure the notification is left in place so the user can try again; nothing crashes.
 */
class NewMailActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val (action, target) = mailActionFrom(intent) ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val useCase = KoinPlatform.getKoinOrNull()?.get<HandleNewMailActionUseCase>() ?: return@launch
                useCase(action, target)
            } catch (_: Exception) {
                // Leave the notification so the action can be retried.
            } finally {
                pending.finish()
            }
        }
    }
}
