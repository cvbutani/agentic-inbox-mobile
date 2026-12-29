package com.sonicstarsolutions.agentic.inbox.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

/**
 * Type-safe navigation destinations for Navigation 3.
 *
 * Each destination is a [NavKey] carried directly on the back stack. Arguments travel as
 * constructor properties instead of encoded route strings, so they stay strongly typed.
 */
sealed interface AppDestination : NavKey

@Serializable
data object Splash : AppDestination

@Serializable
data object Onboarding : AppDestination

@Serializable
data object MailboxPicker : AppDestination

@Serializable
data class Inbox(
    val mailboxId: String,
    val mailboxName: String,
    /** Set for the merged "All inboxes" view of a domain; [mailboxId] is then blank, since every
     * row names its own mailbox. */
    val domain: String? = null,
) : AppDestination

@Serializable
data class EmailThread(
    val mailboxId: String,
    val emailId: String,
    val threadId: String?,
) : AppDestination

@Serializable
data class Compose(
    val mailboxId: String,
    /** Name of a [com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode] value — plain
     * String rather than the enum itself, so this destination doesn't need its own polymorphic
     * serializer registration for a nested type. */
    val mode: String,
    val emailId: String? = null,
    val threadId: String? = null,
    /** Set when resuming a saved draft from the Drafts folder; null for a fresh compose. */
    val draftId: String? = null,
    /** Set when composing from the domain-wide "All inboxes": the sender is then picked from the
     * domain's mailboxes rather than fixed by [mailboxId]. */
    val domain: String? = null,
    /** Token for content shared from another app, collected from [ShareRouter] once. Null for
     * an ordinary compose. */
    val shareId: String? = null,
) : AppDestination

/** App-level settings (backend, device preferences, about, sign out), as opposed to
 * [MailboxSettings], which belongs to one mailbox. */
@Serializable
data object AppSettings : AppDestination

@Serializable
data class MailboxSettings(
    val mailboxId: String,
) : AppDestination

/** Import mail from another provider (IMAP) into one mailbox. */
@Serializable
data class MailboxImport(
    val mailboxId: String,
) : AppDestination

@Serializable
data class Scheduled(
    val mailboxId: String,
) : AppDestination

@Serializable
data class Search(
    val mailboxId: String,
    /** Set to search every mailbox on this domain instead of just [mailboxId]. */
    val domain: String? = null,
    /** Text to search for on arrival (an address picked from a message). */
    val initialQuery: String = "",
    /** A sender address to filter on arrival. */
    val initialFrom: String = "",
) : AppDestination

/**
 * Back stack save/restore configuration.
 *
 * On Android alone the reflection-based [androidx.navigation3.runtime.rememberNavBackStack] overload
 * would work, but iOS (and any non-JVM target) has no reflection, so we register every destination
 * for polymorphic serialization of [NavKey] explicitly. This makes the back stack survivable across
 * process death and configuration changes on all targets.
 */
internal val appNavConfiguration = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(Splash::class, Splash.serializer())
            subclass(Onboarding::class, Onboarding.serializer())
            subclass(MailboxPicker::class, MailboxPicker.serializer())
            subclass(Inbox::class, Inbox.serializer())
            subclass(EmailThread::class, EmailThread.serializer())
            subclass(Compose::class, Compose.serializer())
            subclass(Search::class, Search.serializer())
            subclass(AppSettings::class, AppSettings.serializer())
            subclass(MailboxSettings::class, MailboxSettings.serializer())
            subclass(MailboxImport::class, MailboxImport.serializer())
            subclass(Scheduled::class, Scheduled.serializer())
        }
    }
}
