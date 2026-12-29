package com.sonicstarsolutions.agentic.inbox.ui

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A user-facing message held by a ViewModel without loading resources off the UI thread.
 *
 * ViewModels only know *what* to say - a fixed string resource key (with arguments), a plural
 * key and count, or a free-form string handed back by the server. Composables resolve it with
 * [asString] at render time, so switching the device locale re-renders the copy in the new
 * language and unit tests can assert on the key without touching Compose resources.
 *
 * Arguments may themselves be [UiMessage]s (for example a localised folder name inside a
 * "Moved to ..." sentence); they are resolved before formatting.
 */
sealed interface UiMessage {
    /** A string that is not owned by the app's copy - typically a server error message. */
    data class Text(val value: String) : UiMessage

    /** A fixed string resource, optionally formatted with [args]. */
    data class Resource(val resource: StringResource, val args: List<Any> = emptyList()) : UiMessage

    /** A plural string resource, formatted with [quantity] and [args]. */
    data class Plural(val resource: PluralStringResource, val quantity: Int, val args: List<Any> = emptyList()) : UiMessage

    /** Several problems shown together, space-separated (e.g. multiple failed share attachments). */
    data class Combined(val parts: List<UiMessage>) : UiMessage
}

@Composable
fun UiMessage.asString(): String = when (this) {
    is UiMessage.Text -> value
    is UiMessage.Resource -> {
        val resolved = ArrayList<Any>(args.size)
        for (arg in args) resolved.add(if (arg is UiMessage) arg.asString() else arg)
        safeStringResource(resource, *resolved.toTypedArray())
    }
    is UiMessage.Plural -> {
        val resolved = ArrayList<Any>(args.size)
        for (arg in args) resolved.add(if (arg is UiMessage) arg.asString() else arg)
        safePluralStringResource(resource, quantity, *resolved.toTypedArray())
    }
    is UiMessage.Combined -> parts.map { it.asString() }.joinToString(" ")
}

private val FORMAT_PLACEHOLDER = Regex("""%(\d+)\$[sd]""")

/**
 * Formats a Compose string resource template by substituting `%1$s` / `%1$d` placeholders
 * directly instead of routing arguments through String.format. User-controlled content (subjects,
 * folder/mailbox names containing `%`) is inserted verbatim and can never be parsed as a format
 * specifier.
 */
internal fun formatStringTemplate(template: String, args: List<Any>): String {
    if (args.isEmpty()) return template
    return FORMAT_PLACEHOLDER.replace(template) { match ->
        val index = match.groupValues[1].toIntOrNull()?.minus(1)
        if (index != null && index in args.indices) args[index].toString() else match.value
    }
}

@Composable
fun safeStringResource(resource: StringResource, vararg args: Any): String {
    val template = stringResource(resource)
    return formatStringTemplate(template, args.toList())
}

@Composable
fun safePluralStringResource(resource: PluralStringResource, quantity: Int, vararg args: Any): String {
    val template = pluralStringResource(resource, quantity)
    return formatStringTemplate(template, args.toList())
}

@Composable
fun UiMessage?.asStringOrNull(): String? = if (this == null) null else asString()

/** Keeps the existing `t.message ?: t::class.simpleName ?: fallback` behaviour, with the fallback
 * held as a resource key instead of an English literal. */
fun Throwable.toUiMessage(fallback: StringResource): UiMessage {
    val serverMessage = message
    if (serverMessage != null) return UiMessage.Text(serverMessage)
    val typeName = this::class.simpleName
    return if (typeName != null) UiMessage.Text(typeName) else UiMessage.Resource(fallback)
}

/** Like [toUiMessage] for places that previously fell straight back to a literal without the
 * exception type name. */
fun Throwable.toUiMessageOr(fallback: StringResource): UiMessage {
    val serverMessage = message
    return if (serverMessage != null) UiMessage.Text(serverMessage) else UiMessage.Resource(fallback)
}
