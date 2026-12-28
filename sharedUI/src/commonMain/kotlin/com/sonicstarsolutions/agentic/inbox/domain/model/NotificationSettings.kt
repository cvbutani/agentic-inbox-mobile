package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * The user's new-mail notification choices. Local to this device, like [SwipeSettings]: not part
 * of any mailbox's server-side settings, which sync to the backend and the web client.
 */
@Serializable
data class NotificationSettings(
    val enabled: Boolean = false,
    val defaultIntervalMinutes: Int = NotificationIntervals.DEFAULT_MINUTES,
    /** Only the mailboxes that differ from the defaults; any other mailbox follows them. */
    val mailboxes: Map<String, MailboxNotificationOverride> = emptyMap(),
    val quietHours: QuietHours = QuietHours(),
) {
    fun isEnabledFor(mailboxId: String): Boolean = enabled && (mailboxes[mailboxId]?.enabled ?: true)

    /** How often [mailboxId] should be checked, never below what background work allows. */
    fun intervalFor(mailboxId: String): Int =
        (mailboxes[mailboxId]?.intervalMinutes ?: defaultIntervalMinutes)
            .coerceAtLeast(NotificationIntervals.MINIMUM_MINUTES)

    fun enabledMailboxes(allMailboxIds: Collection<String>): List<String> = allMailboxIds.filter(::isEnabledFor)

    /** The interval the one background job must run at, or null when there is nothing to check. */
    fun shortestInterval(allMailboxIds: Collection<String>): Int? =
        enabledMailboxes(allMailboxIds).minOfOrNull(::intervalFor)
}

@Serializable
data class MailboxNotificationOverride(
    val enabled: Boolean = true,
    /** Null follows [NotificationSettings.defaultIntervalMinutes]. */
    val intervalMinutes: Int? = null,
)

/**
 * A daily window (local time, minutes since midnight) during which new-mail notifications are
 * posted silently. Mail is still checked and its state still advances, so nothing is lost.
 *
 * A window whose start and end are the same is empty: quiet hours are off, which matches the
 * explicit [enabled] switch rather than silently mute notifications for the whole day.
 * Helixes that cross midnight (start > end) are active from start to midnight and midnight to end.
 */
@Serializable
data class QuietHours(
    val enabled: Boolean = false,
    val startMinute: Int = DEFAULT_START_MINUTE,
    val endMinute: Int = DEFAULT_END_MINUTE,
) {
    /** Clamps stored values into a valid time of day. */
    fun normalized(): QuietHours = copy(
        startMinute = startMinute.coerceIn(0, MINUTES_PER_DAY - 1),
        endMinute = endMinute.coerceIn(0, MINUTES_PER_DAY - 1),
    )

    /** Whether [minuteOfDay] falls in the window, start inclusive and end exclusive. */
    fun isActiveAtMinute(minuteOfDay: Int): Boolean {
        if (!enabled) return false
        val start = startMinute.coerceIn(0, MINUTES_PER_DAY - 1)
        val end = endMinute.coerceIn(0, MINUTES_PER_DAY - 1)
        if (start == end) return false
        val minute = ((minuteOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return if (start < end) {
            minute in start until end
        } else {
            minute >= start || minute < end
        }
    }

    /** Whether the local time of [epochMillis] in [zone] falls in the window. */
    fun isActiveAt(
        epochMillis: Long,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): Boolean {
        if (!enabled) return false
        val local = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone)
        return isActiveAtMinute(local.hour * 60 + local.minute)
    }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val DEFAULT_START_MINUTE = 22 * 60
        const val DEFAULT_END_MINUTE = 7 * 60
    }
}

/** "22:00" for 1320; always 24-hour so it is unambiguous on every device. */
fun formatMinuteOfDay(minuteOfDay: Int): String {
    val minute = ((minuteOfDay % QuietHours.MINUTES_PER_DAY) + QuietHours.MINUTES_PER_DAY) % QuietHours.MINUTES_PER_DAY
    val hour = minute / 60
    val rest = minute % 60
    return "${hour.toString().padStart(2, '0')}:${rest.toString().padStart(2, '0')}"
}

object NotificationIntervals {
    /** Android's floor for periodic background work. */
    const val MINIMUM_MINUTES = 15
    const val DEFAULT_MINUTES = 30
    val choices: List<Int> = listOf(15, 30, 60, 120, 240)
}
