package com.sonicstarsolutions.agentic.inbox.ui.compose

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.send_later_later_today
import agentic_inbox.sharedui.generated.resources.send_later_monday_morning
import agentic_inbox.sharedui.generated.resources.send_later_problem_too_far
import agentic_inbox.sharedui.generated.resources.send_later_problem_too_soon
import agentic_inbox.sharedui.generated.resources.send_later_tomorrow_afternoon
import agentic_inbox.sharedui.generated.resources.send_later_tomorrow_morning
import androidx.compose.runtime.Composable
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.util.SendLater
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

fun SendLater.Problem.toUiMessage(): UiMessage = when (this) {
    SendLater.Problem.TOO_SOON -> UiMessage.Resource(Res.string.send_later_problem_too_soon)
    SendLater.Problem.TOO_FAR -> UiMessage.Resource(Res.string.send_later_problem_too_far)
}

@Composable
fun SendLater.Preset.label(): String = when (this) {
    SendLater.Preset.LATER_TODAY -> safeStringResource(Res.string.send_later_later_today)
    SendLater.Preset.TOMORROW_MORNING -> safeStringResource(Res.string.send_later_tomorrow_morning)
    SendLater.Preset.TOMORROW_AFTERNOON -> safeStringResource(Res.string.send_later_tomorrow_afternoon)
    SendLater.Preset.MONDAY_MORNING -> safeStringResource(Res.string.send_later_monday_morning)
}
