package com.sonicstarsolutions.agentic.inbox.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Manifest-registered and exported=false, so it works while the app is backgrounded or swiped
 * away. The actual server call happens in [NewMailActionWorker] via WorkManager, because a
 * BroadcastReceiver's ~10 second lifetime is too short for the network round trips.
 */
class NewMailActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val (action, target) = mailActionFrom(intent) ?: return
        enqueueMailAction(context, action, target)
    }
}
