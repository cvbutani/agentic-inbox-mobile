package com.sonicstarsolutions.agentic.inbox.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.swipe_left
import agentic_inbox.sharedui.generated.resources.swipe_right
import agentic_inbox.sharedui.generated.resources.swipe_section
import agentic_inbox.sharedui.generated.resources.swipe_section_description
import com.sonicstarsolutions.agentic.inbox.domain.model.SwipeAction
import com.sonicstarsolutions.agentic.inbox.domain.model.SwipeSettings
import com.sonicstarsolutions.agentic.inbox.ui.inbox.swipeActionSettingLabel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SectionLabel
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

/**
 * What swiping an inbox row right or left does. These are device preferences, so they apply the
 * moment a choice is made and are saved on this device only. They live in app Settings rather than
 * a mailbox's settings because they are not tied to any one mailbox.
 */
@Composable
internal fun SwipeActionsSection(
    settings: SwipeSettings,
    onSwipeRightChanged: (SwipeAction) -> Unit,
    onSwipeLeftChanged: (SwipeAction) -> Unit,
) {
    SectionLabel(safeStringResource(Res.string.swipe_section))
    Text(
        text = safeStringResource(Res.string.swipe_section_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SwipeActionPicker(safeStringResource(Res.string.swipe_right), settings.swipeRight, onSwipeRightChanged)
    SwipeActionPicker(safeStringResource(Res.string.swipe_left), settings.swipeLeft, onSwipeLeftChanged)
}

@Composable
private fun SwipeActionPicker(
    label: String,
    selected: SwipeAction,
    onSelected: (SwipeAction) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                text = swipeActionSettingLabel(selected),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SwipeAction.entries.forEach { action ->
                val actionLabel = swipeActionSettingLabel(action)
                DropdownMenuItem(
                    text = { Text(actionLabel) },
                    onClick = {
                        expanded = false
                        onSelected(action)
                    },
                )
            }
        }
    }
}
