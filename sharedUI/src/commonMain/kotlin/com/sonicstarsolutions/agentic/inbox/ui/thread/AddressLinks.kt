package com.sonicstarsolutions.agentic.inbox.ui.thread

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.thread_address_options
import agentic_inbox.sharedui.generated.resources.thread_copy_address
import agentic_inbox.sharedui.generated.resources.thread_search_for
import agentic_inbox.sharedui.generated.resources.thread_search_mail_from
import agentic_inbox.sharedui.generated.resources.you
import com.sonicstarsolutions.agentic.inbox.util.EmailAddressUtils
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource


/**
 * Height of each address line, and so of each name's tap area: about one line of bodySmall, so
 * an open header is as dense as a closed one. Below the 48dp floor on purpose; at 48dp every
 * line carried ~16dp of empty space above and below its text.
 */
private val AddressRowHeight = 24.dp

/** What picking a person's name does: the menu offers these two. */
internal class AddressActions(
    val onCopy: (address: String) -> Unit,
    /** Search the mailbox for mail sent by this address. */
    val onSearchFrom: (address: String) -> Unit,
    /** Search the mailbox for mail mentioning this address anywhere (To, Cc, Reply-To). */
    val onSearchFor: (address: String) -> Unit,
)

/** One header line — "to", "cc" or "reply-to" — with each person on it tappable. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddressLine(
    label: String,
    people: List<EmailAddressUtils.Person>,
    ownEmail: String?,
    /** True for the From line: its menu searches by sender rather than for the address anywhere. */
    isSender: Boolean,
    actions: AddressActions,
    modifier: Modifier = Modifier,
) {
    if (people.isEmpty()) return
    Row(modifier = modifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // As wide as the word itself: a shared column sized for "reply-to" left a wide gap after
        // "to". The label is not a tap target, so it takes no touch-target padding.
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier
                .heightIn(min = AddressRowHeight)
                .wrapContentHeight(Alignment.CenterVertically),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            people.forEachIndexed { index, person ->
                AddressLink(
                    person = person,
                    ownEmail = ownEmail,
                    isSender = isSender,
                    actions = actions,
                    trailingComma = index < people.lastIndex,
                )
            }
        }
    }
}

/** A person's name as a tap target. Tapping opens a small menu: copy the address, or search for it. */
@Composable
internal fun AddressLink(
    person: EmailAddressUtils.Person,
    ownEmail: String?,
    isSender: Boolean,
    actions: AddressActions,
    modifier: Modifier = Modifier,
    trailingComma: Boolean = false,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodySmall,
) {
    var open by remember { mutableStateOf(false) }
    val own = ownEmail != null && person.address.equals(ownEmail, ignoreCase = true)
    val youLabel = safeStringResource(Res.string.you)
    val shown = if (own && person.name == null) youLabel else person.label
    val searchName = if (own && person.name == null) person.address else shown
    val optionsLabel = safeStringResource(Res.string.thread_address_options, person.address)
    val searchLabel = safeStringResource(
        if (isSender) Res.string.thread_search_mail_from else Res.string.thread_search_for,
        searchName,
    )
    Box(modifier = modifier) {
        Text(
            text = if (trailingComma) "$shown," else shown,
            style = style,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // A full line tall to tap, but only as wide as the name and start-aligned:
            // minimumInteractiveComponentSize also forced 48dp of width and centred short names.
            modifier = Modifier
                .heightIn(min = AddressRowHeight)
                .clickable(role = Role.Button, onClickLabel = optionsLabel) { open = true }
                .wrapContentHeight(Alignment.CenterVertically),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // The address itself heads the menu: names can be misleading, the address is what is copied.
            Text(
                text = person.address,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DropdownMenuItem(
                text = { Text(safeStringResource(Res.string.thread_copy_address)) },
                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                onClick = { open = false; actions.onCopy(person.address) },
            )
            DropdownMenuItem(
                // "Search for You" says nothing; the address does.
                text = { Text(searchLabel) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                onClick = {
                    open = false
                    if (isSender) actions.onSearchFrom(person.address) else actions.onSearchFor(person.address)
                },
            )
        }
    }
}
