package com.sonicstarsolutions.agentic.inbox.ui.compose

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.compose_quote_date
import agentic_inbox.sharedui.generated.resources.compose_quote_from
import agentic_inbox.sharedui.generated.resources.compose_quote_original
import agentic_inbox.sharedui.generated.resources.compose_quote_subject
import com.sonicstarsolutions.agentic.inbox.ui.loadTimeFormatLabels
import org.jetbrains.compose.resources.getString

/** Loads the localized quote-block labels for the composer's reply/forward prefill. */
fun interface ComposePrefillStrings {
    suspend fun load(): ComposePrefillLabels

    companion object {
        val English = ComposePrefillStrings { ComposePrefillLabels.English }
    }
}

/** Production implementation; suspended so resources are read off the composition. */
class ResourceComposePrefillStrings : ComposePrefillStrings {
    override suspend fun load(): ComposePrefillLabels = ComposePrefillLabels(
        originalMessage = getString(Res.string.compose_quote_original),
        fromPattern = getString(Res.string.compose_quote_from),
        datePattern = getString(Res.string.compose_quote_date),
        subjectPattern = getString(Res.string.compose_quote_subject),
        timeLabels = loadTimeFormatLabels(),
    )
}
