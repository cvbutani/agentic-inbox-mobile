package com.sonicstarsolutions.agentic.inbox.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Localised vocabulary and format patterns used by [EmailDayGrouper]. */
data class DayLabels(
    val today: String,
    val yesterday: String,
    val weekdays: List<String>,
    val months: List<String>,
    val datePattern: String,
    val dateYearPattern: String,
) {
    companion object {
        val English = DayLabels(
            today = "Today",
            yesterday = "Yesterday",
            weekdays = TimeFormatLabels.English.weekdays,
            months = listOf(
                "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December",
            ),
            datePattern = "%1\$d %2\$s",
            dateYearPattern = "%1\$d %2\$s %3\$d",
        )
    }
}

/** One calendar day of a list: the [date], the [name] a day header shows, and its [items]. */
data class DayGroup<T>(
    val date: LocalDate,
    val name: String,
    val items: List<T>,
)

/**
 * Splits a list into calendar days for the inbox and the thread, so both read the same way.
 * Pure: the caller passes `now`, the zone and [labels], which keeps it testable and keeps day
 * arithmetic out of composables.
 */
object EmailDayGrouper {
    /**
     * Groups [items] by the local day of [instantOf]. Items keep their relative order; groups
     * appear in the order their day is first met. A day that reappears later in an unsorted list
     * joins its earlier group, so a header date is never repeated (it is also the lazy-list key).
     */
    fun <T> group(
        items: List<T>,
        instantOf: (T) -> Instant,
        now: Instant,
        zone: TimeZone,
        labels: DayLabels = DayLabels.English,
    ): List<DayGroup<T>> {
        if (items.isEmpty()) return emptyList()
        val today = now.toLocalDateTime(zone).date
        val byDate = LinkedHashMap<LocalDate, MutableList<T>>()
        for (item in items) {
            byDate.getOrPut(instantOf(item).toLocalDateTime(zone).date) { mutableListOf() }.add(item)
        }
        return byDate.map { (date, dayItems) -> DayGroup(date, dayName(date, today, labels), dayItems) }
    }

    /**
     * Parses a server timestamp for grouping. A message whose date cannot be read lands on the
     * epoch day rather than crashing the list.
     */
    fun instantOrEpoch(dateString: String): Instant =
        try {
            Instant.parse(dateString)
        } catch (e: Exception) {
            Instant.fromEpochMilliseconds(0)
        }

    /** "Today", "Yesterday", the weekday inside a week, then "3 July" (+ year once it differs). */
    fun dayName(date: LocalDate, today: LocalDate, labels: DayLabels = DayLabels.English): String = when (date.daysUntil(today)) {
        0 -> labels.today
        1 -> labels.yesterday
        in 2..6 -> labels.weekdays[date.dayOfWeek.ordinal]
        else -> {
            val month = labels.months[date.month.ordinal]
            if (date.year == today.year) {
                labels.datePattern.formatPattern(date.day, month)
            } else {
                labels.dateYearPattern.formatPattern(date.day, month, date.year)
            }
        }
    }
}
