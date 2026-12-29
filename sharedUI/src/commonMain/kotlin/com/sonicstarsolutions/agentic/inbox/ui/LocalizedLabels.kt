package com.sonicstarsolutions.agentic.inbox.ui

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.day_pattern_date
import agentic_inbox.sharedui.generated.resources.day_pattern_date_year
import agentic_inbox.sharedui.generated.resources.month_april
import agentic_inbox.sharedui.generated.resources.month_august
import agentic_inbox.sharedui.generated.resources.month_december
import agentic_inbox.sharedui.generated.resources.month_february
import agentic_inbox.sharedui.generated.resources.month_january
import agentic_inbox.sharedui.generated.resources.month_july
import agentic_inbox.sharedui.generated.resources.month_june
import agentic_inbox.sharedui.generated.resources.month_march
import agentic_inbox.sharedui.generated.resources.month_may
import agentic_inbox.sharedui.generated.resources.month_november
import agentic_inbox.sharedui.generated.resources.month_october
import agentic_inbox.sharedui.generated.resources.month_september
import agentic_inbox.sharedui.generated.resources.month_short_apr
import agentic_inbox.sharedui.generated.resources.month_short_aug
import agentic_inbox.sharedui.generated.resources.month_short_dec
import agentic_inbox.sharedui.generated.resources.month_short_feb
import agentic_inbox.sharedui.generated.resources.month_short_jan
import agentic_inbox.sharedui.generated.resources.month_short_jul
import agentic_inbox.sharedui.generated.resources.month_short_jun
import agentic_inbox.sharedui.generated.resources.month_short_mar
import agentic_inbox.sharedui.generated.resources.month_short_may
import agentic_inbox.sharedui.generated.resources.month_short_nov
import agentic_inbox.sharedui.generated.resources.month_short_oct
import agentic_inbox.sharedui.generated.resources.month_short_sep
import agentic_inbox.sharedui.generated.resources.schedule_pattern_date
import agentic_inbox.sharedui.generated.resources.schedule_pattern_date_year
import agentic_inbox.sharedui.generated.resources.schedule_pattern_today
import agentic_inbox.sharedui.generated.resources.schedule_pattern_tomorrow
import agentic_inbox.sharedui.generated.resources.time_am
import agentic_inbox.sharedui.generated.resources.time_pattern_absolute
import agentic_inbox.sharedui.generated.resources.time_pattern_clock
import agentic_inbox.sharedui.generated.resources.time_pattern_month_day
import agentic_inbox.sharedui.generated.resources.time_pattern_month_day_year
import agentic_inbox.sharedui.generated.resources.time_pm
import agentic_inbox.sharedui.generated.resources.time_today
import agentic_inbox.sharedui.generated.resources.time_tomorrow
import agentic_inbox.sharedui.generated.resources.time_yesterday
import agentic_inbox.sharedui.generated.resources.weekday_friday
import agentic_inbox.sharedui.generated.resources.weekday_monday
import agentic_inbox.sharedui.generated.resources.weekday_saturday
import agentic_inbox.sharedui.generated.resources.weekday_short_fri
import agentic_inbox.sharedui.generated.resources.weekday_short_mon
import agentic_inbox.sharedui.generated.resources.weekday_short_sat
import agentic_inbox.sharedui.generated.resources.weekday_short_sun
import agentic_inbox.sharedui.generated.resources.weekday_short_thu
import agentic_inbox.sharedui.generated.resources.weekday_short_tue
import agentic_inbox.sharedui.generated.resources.weekday_short_wed
import agentic_inbox.sharedui.generated.resources.weekday_sunday
import agentic_inbox.sharedui.generated.resources.weekday_thursday
import agentic_inbox.sharedui.generated.resources.weekday_tuesday
import agentic_inbox.sharedui.generated.resources.weekday_wednesday
import agentic_inbox.sharedui.generated.resources.attachment_summary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.sonicstarsolutions.agentic.inbox.util.DayLabels
import com.sonicstarsolutions.agentic.inbox.util.ScheduleTimeLabels
import com.sonicstarsolutions.agentic.inbox.util.TimeFormatLabels
import com.sonicstarsolutions.agentic.inbox.util.formatFileSize
import org.jetbrains.compose.resources.getString

@Composable
private fun weekdayNames(): List<String> {
    val monday = safeStringResource(Res.string.weekday_monday)
    val tuesday = safeStringResource(Res.string.weekday_tuesday)
    val wednesday = safeStringResource(Res.string.weekday_wednesday)
    val thursday = safeStringResource(Res.string.weekday_thursday)
    val friday = safeStringResource(Res.string.weekday_friday)
    val saturday = safeStringResource(Res.string.weekday_saturday)
    val sunday = safeStringResource(Res.string.weekday_sunday)
    return remember(monday, tuesday, wednesday, thursday, friday, saturday, sunday) {
        listOf(monday, tuesday, wednesday, thursday, friday, saturday, sunday)
    }
}

@Composable
private fun shortWeekdayNames(): List<String> {
    val monday = safeStringResource(Res.string.weekday_short_mon)
    val tuesday = safeStringResource(Res.string.weekday_short_tue)
    val wednesday = safeStringResource(Res.string.weekday_short_wed)
    val thursday = safeStringResource(Res.string.weekday_short_thu)
    val friday = safeStringResource(Res.string.weekday_short_fri)
    val saturday = safeStringResource(Res.string.weekday_short_sat)
    val sunday = safeStringResource(Res.string.weekday_short_sun)
    return remember(monday, tuesday, wednesday, thursday, friday, saturday, sunday) {
        listOf(monday, tuesday, wednesday, thursday, friday, saturday, sunday)
    }
}

@Composable
private fun monthNames(): List<String> {
    val january = safeStringResource(Res.string.month_january)
    val february = safeStringResource(Res.string.month_february)
    val march = safeStringResource(Res.string.month_march)
    val april = safeStringResource(Res.string.month_april)
    val may = safeStringResource(Res.string.month_may)
    val june = safeStringResource(Res.string.month_june)
    val july = safeStringResource(Res.string.month_july)
    val august = safeStringResource(Res.string.month_august)
    val september = safeStringResource(Res.string.month_september)
    val october = safeStringResource(Res.string.month_october)
    val november = safeStringResource(Res.string.month_november)
    val december = safeStringResource(Res.string.month_december)
    return remember(january, february, march, april, may, june, july, august, september, october, november, december) {
        listOf(january, february, march, april, may, june, july, august, september, october, november, december)
    }
}

@Composable
private fun shortMonthNames(): List<String> {
    val january = safeStringResource(Res.string.month_short_jan)
    val february = safeStringResource(Res.string.month_short_feb)
    val march = safeStringResource(Res.string.month_short_mar)
    val april = safeStringResource(Res.string.month_short_apr)
    val may = safeStringResource(Res.string.month_short_may)
    val june = safeStringResource(Res.string.month_short_jun)
    val july = safeStringResource(Res.string.month_short_jul)
    val august = safeStringResource(Res.string.month_short_aug)
    val september = safeStringResource(Res.string.month_short_sep)
    val october = safeStringResource(Res.string.month_short_oct)
    val november = safeStringResource(Res.string.month_short_nov)
    val december = safeStringResource(Res.string.month_short_dec)
    return remember(january, february, march, april, may, june, july, august, september, october, november, december) {
        listOf(january, february, march, april, may, june, july, august, september, october, november, december)
    }
}

/** Reads the device-locale date/time vocabulary once per composition from Compose resources. */
@Composable
fun rememberTimeFormatLabels(): TimeFormatLabels {
    val yesterday = safeStringResource(Res.string.time_yesterday)
    val weekdays = weekdayNames()
    val months = shortMonthNames()
    val am = safeStringResource(Res.string.time_am)
    val pm = safeStringResource(Res.string.time_pm)
    val clockPattern = safeStringResource(Res.string.time_pattern_clock)
    val monthDayPattern = safeStringResource(Res.string.time_pattern_month_day)
    val monthDayYearPattern = safeStringResource(Res.string.time_pattern_month_day_year)
    val absolutePattern = safeStringResource(Res.string.time_pattern_absolute)
    return remember(
        yesterday, weekdays, months, am, pm, clockPattern,
        monthDayPattern, monthDayYearPattern, absolutePattern,
    ) {
        TimeFormatLabels(
            yesterday = yesterday,
            weekdays = weekdays,
            months = months,
            am = am,
            pm = pm,
            clockPattern = clockPattern,
            monthDayPattern = monthDayPattern,
            monthDayYearPattern = monthDayYearPattern,
            absolutePattern = absolutePattern,
        )
    }
}

@Composable
fun rememberDayLabels(): DayLabels {
    val today = safeStringResource(Res.string.time_today)
    val yesterday = safeStringResource(Res.string.time_yesterday)
    val weekdays = weekdayNames()
    val months = monthNames()
    val datePattern = safeStringResource(Res.string.day_pattern_date)
    val dateYearPattern = safeStringResource(Res.string.day_pattern_date_year)
    return remember(today, yesterday, weekdays, months, datePattern, dateYearPattern) {
        DayLabels(
            today = today,
            yesterday = yesterday,
            weekdays = weekdays,
            months = months,
            datePattern = datePattern,
            dateYearPattern = dateYearPattern,
        )
    }
}

@Composable
fun rememberScheduleTimeLabels(): ScheduleTimeLabels {
    val today = safeStringResource(Res.string.time_today)
    val tomorrow = safeStringResource(Res.string.time_tomorrow)
    val weekdaysShort = shortWeekdayNames()
    val monthsShort = shortMonthNames()
    val am = safeStringResource(Res.string.time_am)
    val pm = safeStringResource(Res.string.time_pm)
    val clockPattern = safeStringResource(Res.string.time_pattern_clock)
    val todayPattern = safeStringResource(Res.string.schedule_pattern_today)
    val tomorrowPattern = safeStringResource(Res.string.schedule_pattern_tomorrow)
    val datePattern = safeStringResource(Res.string.schedule_pattern_date)
    val dateYearPattern = safeStringResource(Res.string.schedule_pattern_date_year)
    return remember(
        today, tomorrow, weekdaysShort, monthsShort, am, pm, clockPattern,
        todayPattern, tomorrowPattern, datePattern, dateYearPattern,
    ) {
        ScheduleTimeLabels(
            today = today,
            tomorrow = tomorrow,
            weekdaysShort = weekdaysShort,
            monthsShort = monthsShort,
            am = am,
            pm = pm,
            clockPattern = clockPattern,
            todayPattern = todayPattern,
            tomorrowPattern = tomorrowPattern,
            datePattern = datePattern,
            dateYearPattern = dateYearPattern,
        )
    }
}

/** Suspend counterpart for screens that prefill generated text (the composer) off the UI thread. */
suspend fun loadTimeFormatLabels(): TimeFormatLabels = TimeFormatLabels(
    yesterday = getString(Res.string.time_yesterday),
    weekdays = listOf(
        getString(Res.string.weekday_monday),
        getString(Res.string.weekday_tuesday),
        getString(Res.string.weekday_wednesday),
        getString(Res.string.weekday_thursday),
        getString(Res.string.weekday_friday),
        getString(Res.string.weekday_saturday),
        getString(Res.string.weekday_sunday),
    ),
    months = listOf(
        getString(Res.string.month_short_jan),
        getString(Res.string.month_short_feb),
        getString(Res.string.month_short_mar),
        getString(Res.string.month_short_apr),
        getString(Res.string.month_short_may),
        getString(Res.string.month_short_jun),
        getString(Res.string.month_short_jul),
        getString(Res.string.month_short_aug),
        getString(Res.string.month_short_sep),
        getString(Res.string.month_short_oct),
        getString(Res.string.month_short_nov),
        getString(Res.string.month_short_dec),
    ),
    am = getString(Res.string.time_am),
    pm = getString(Res.string.time_pm),
    clockPattern = getString(Res.string.time_pattern_clock),
    monthDayPattern = getString(Res.string.time_pattern_month_day),
    monthDayYearPattern = getString(Res.string.time_pattern_month_day_year),
    absolutePattern = getString(Res.string.time_pattern_absolute),
)

/** "1 attachment (2.8 MB)" / "3 attachments (2 KB)" in the device language, or null when there
 * are no files or the metadata is unknown. */
@Composable
fun attachmentSummaryLabel(count: Int?, totalBytes: Long?): String? {
    if (count == null || totalBytes == null || count <= 0) return null
    return safePluralStringResource(Res.plurals.attachment_summary, count, count, formatFileSize(totalBytes))
}
