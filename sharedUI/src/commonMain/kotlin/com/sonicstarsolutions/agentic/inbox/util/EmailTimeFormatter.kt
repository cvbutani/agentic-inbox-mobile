package com.sonicstarsolutions.agentic.inbox.util

import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** Replaces `%1$s` / `%1$d` placeholders in a resource-backed format pattern. */
internal fun String.formatPattern(vararg args: Any): String {
    var result = this
    args.forEachIndexed { index, arg ->
        val position = index + 1
        result = result.replace("%$position\$s", arg.toString()).replace("%$position\$d", arg.toString())
    }
    return result
}

/** Localised vocabulary and format patterns used by [EmailTimeFormatter]. */
data class TimeFormatLabels(
    val yesterday: String,
    val weekdays: List<String>,
    val months: List<String>,
    val am: String,
    val pm: String,
    val clockPattern: String,
    val monthDayPattern: String,
    val monthDayYearPattern: String,
    val absolutePattern: String,
) {
    companion object {
        val English = TimeFormatLabels(
            yesterday = "Yesterday",
            weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
            months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
            am = "AM",
            pm = "PM",
            clockPattern = "%1\$s:%2\$s %3\$s",
            monthDayPattern = "%1\$s %2\$d",
            monthDayYearPattern = "%1\$s %2\$d, %3\$d",
            absolutePattern = "%1\$s, %2\$s",
        )

        val WeekdayCount = 7
        val MonthCount = 12
    }
}

/**
 * Time label for an email row or a collapsed thread message. Precision scales down as a message
 * ages, the way most mail clients do it: a clock time inside the last 24 hours, "Yesterday" the
 * calendar day after that, the weekday name for the rest of the week, then a plain date beyond a
 * week. Shared by the inbox list and the thread header so both screens speak one time language.
 */
object EmailTimeFormatter {
    internal val WEEKDAY_NAMES: Array<String> = TimeFormatLabels.English.weekdays.toTypedArray()
    internal val MONTH_ABBREVIATIONS: Array<String> = TimeFormatLabels.English.months.toTypedArray()

    fun format(
        dateString: String,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault(),
        labels: TimeFormatLabels = TimeFormatLabels.English,
    ): String = try {
        val messageInstant = Instant.parse(dateString)
        if (now - messageInstant < 24.hours) {
            formatClockTime(messageInstant, zone, labels)
        } else {
            val today = now.toLocalDateTime(zone).date
            val messageDate = messageInstant.toLocalDateTime(zone).date
            when (messageDate.daysUntil(today)) {
                1 -> labels.yesterday
                in 2..6 -> labels.weekdays[messageDate.dayOfWeek.ordinal]
                else -> {
                    val month = labels.months[messageDate.month.ordinal]
                    if (messageDate.year == today.year) {
                        labels.monthDayPattern.formatPattern(month, messageDate.day)
                    } else {
                        labels.monthDayYearPattern.formatPattern(month, messageDate.day, messageDate.year)
                    }
                }
            }
        }
    } catch (e: Exception) {
        dateString.take(10)
    }

    /**
     * The clock time alone ("8:15 AM"), for rows that sit under a day header: the header already
     * says which day, so repeating it on every row is noise. Rows with no header use [format].
     */
    fun formatClock(
        dateString: String,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        labels: TimeFormatLabels = TimeFormatLabels.English,
    ): String = try {
        formatClockTime(Instant.parse(dateString), zone, labels)
    } catch (e: Exception) {
        dateString.take(10)
    }

    /** The full date-and-time line on an expanded thread message: "Jul 17, 2026, 3:00 PM".
     * Always absolute - this is the one place precision beats brevity. */
    fun formatAbsolute(
        dateString: String,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        labels: TimeFormatLabels = TimeFormatLabels.English,
    ): String = try {
        val instant = Instant.parse(dateString)
        val local = instant.toLocalDateTime(zone)
        val month = labels.months[local.month.ordinal]
        val monthDay = labels.monthDayYearPattern.formatPattern(month, local.day, local.year)
        labels.absolutePattern.formatPattern(monthDay, formatClockTime(instant, zone, labels))
    } catch (e: Exception) {
        dateString.take(10)
    }

    private fun formatClockTime(instant: Instant, zone: TimeZone, labels: TimeFormatLabels): String {
        val local = instant.toLocalDateTime(zone)
        val hour12 = when (val hour = local.hour % 12) { 0 -> 12; else -> hour }
        val amPm = if (local.hour < 12) labels.am else labels.pm
        val minute = local.minute.toString().padStart(2, '0')
        return labels.clockPattern.formatPattern(hour12, minute, amPm)
    }
}
