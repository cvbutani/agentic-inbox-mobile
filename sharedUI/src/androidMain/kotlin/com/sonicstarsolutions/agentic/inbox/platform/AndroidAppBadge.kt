package com.sonicstarsolutions.agentic.inbox.platform

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Android has no direct "set icon badge" API: launchers derive the badge from active
 * notifications. A dedicated low-importance channel with showBadge enabled and one silent,
 * ongoing notification carrying the count gives the launcher a number and clears cleanly when
 * the count reaches zero. Respects the app's notification permission.
 */
class AndroidAppBadge(
    private val context: Context,
    @DrawableRes private val smallIcon: Int,
) : AppBadge {

    private val manager get() = NotificationManagerCompat.from(context)

    // Lint cannot see that areNotificationsEnabled() covers the permission.
    @SuppressLint("MissingPermission")
    override suspend fun setCount(count: Int) {
        val id = BADGE_ID
        if (count <= 0) {
            manager.cancel(TAG, id)
            return
        }
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Unread count")
                .setDescription("Shows the unread mail count on the app icon")
                .setShowBadge(true)
                .build(),
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(if (count == 1) "1 unread message" else "$count unread messages")
            .setNumber(count)
            .setShowWhen(false)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        manager.notify(TAG, id, notification)
    }

    override suspend fun clear() = setCount(0)

    private companion object {
        const val CHANNEL_ID = "unread_badge"
        const val TAG = "unread_badge"
        const val BADGE_ID = 1
    }
}
