package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.mailbox_settings_retention_never
import agentic_inbox.sharedui.generated.resources.retention_days
import agentic_inbox.sharedui.generated.resources.retention_years
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage

/** The retention periods offered in settings, shortest first; 0 means keep forever and goes last. */
private val RETENTION_PRESETS = listOf(7, 30, 90, 180, 365)

/** "Never", "1 day", "30 days", "1 year", "2 years", or plain days when it isn't a whole number of years. */
internal fun retentionLabel(days: Int): UiMessage = when {
    days == 0 -> UiMessage.Resource(Res.string.mailbox_settings_retention_never)
    days % 365 == 0 -> {
        val years = days / 365
        UiMessage.Plural(Res.plurals.retention_years, years, listOf(years))
    }
    else -> UiMessage.Plural(Res.plurals.retention_days, days, listOf(days))
}

/**
 * The periods to offer: the presets, plus [current] when it is something else (set from the web
 * app, say) so the picker can always show what is in force. "Never" is last.
 */
internal fun retentionChoices(current: Int?): List<Int> {
    val days = (RETENTION_PRESETS + listOfNotNull(current?.takeIf { it > 0 })).distinct().sorted()
    return days + 0
}
