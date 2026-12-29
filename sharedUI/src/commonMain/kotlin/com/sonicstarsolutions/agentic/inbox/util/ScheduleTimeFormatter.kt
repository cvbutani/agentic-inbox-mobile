package com.sonicstarsolutions.agentic.inbox.util

import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** Localised vocabulary and format patterns used by [ScheduleTimeFormatter]. */
data class ScheduleTimeLabels(
    val today: String,
    val tomorrow: String,
    val weekdaysShort: List<String>,
    val monthsShort: List<String>,
    val am: String,
    val pm: String,
    val clockPattern: String,
    val todayPattern: String,
    val tomorrowPattern: String,
    val datePattern: String,
    val dateYearPattern: String,
) {
    companion object {
        val English = ScheduleTimeLabels(
            today = "Today",
            tomorrow = "Tomorrow",
            weekdaysShort = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
            monthsShort = TimeFormatLabels.English.months,
            am = "AM",
            pm = "PM",
            clockPattern = "%1\$s:%2\$s %3\$s",
            todayPattern = "%1\$s, %2\$s",
            tomorrowPattern = "%1\$s, %2\$s",
            datePattern = "%1\$s, %2\$s %3\$d, %4\$s",
            dateYearPattern = "%1\$s, %2\$s %3\$d, %4\$d, %5\$s",
        )
    }
}

/**
 * When a scheduled message goes out. Unlike [EmailTimeFormatter], whose labels count back from
 * now, this one looks forward: "Today, 6:00 PM", "Tomorrow, 8:00 AM", then weekday and date.
 */
object ScheduleTimeFormatter {
    fun format(
        sendAt: String,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault(),
        labels: ScheduleTimeLabels = ScheduleTimeLabels.English,
    ): String = try {
        val local = Instant.parse(sendAt).toLocalDateTime(zone)
        val today = now.toLocalDateTime(zone).date
        val clock = clockTime(local.hour, local.minute, labels)
        when (today.daysUntil(local.date)) {
            0 -> labels.todayPattern.formatPattern(labels.today, clock)
            1 -> labels.tomorrowPattern.formatPattern(labels.tomorrow, clock)
            else -> {
                val weekday = labels.weekdaysShort[local.dayOfWeek.ordinal]
                val month = labels.monthsShort[local.month.ordinal]
                if (local.year == today.year) {
                    labels.datePattern.formatPattern(weekday, month, local.day, clock)
                } else {
                    labels.dateYearPattern.formatPattern(weekday, month, local.day, local.year, clock)
                }
            }
        }
    } catch (e: Exception) {
        sendAt.take(10).ifEmpty { sendAt }
    }

    private fun clockTime(hour: Int, minute: Int, labels: ScheduleTimeLabels): String {
        val hour12 = if (hour % 12 == 0) 12 else hour % 12
        return labels.clockPattern.formatPattern(hour12, minute.toString().padStart(2, '0'), if (hour < 12) labels.am else labels.pm)
    }
}
