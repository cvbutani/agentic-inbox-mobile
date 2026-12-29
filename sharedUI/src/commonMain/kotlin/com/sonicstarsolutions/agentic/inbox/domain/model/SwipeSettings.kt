package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlinx.serialization.Serializable

/** What a swipe on an inbox row can do. Order is the order the settings picker lists them in. */
@Serializable
enum class SwipeAction {
    Archive,
    Delete,
    ToggleRead,
    ToggleStar,
    None,
    ;

    /**
     * True when the action takes the row out of the list, so the swipe may carry it off-screen.
     * False for actions that change the row in place - it has to spring back after them.
     */
    val removesRow: Boolean
        get() = this == Archive || this == Delete
}

/**
 * The user's choice of swipe actions. Local to this device, not part of any mailbox's server-side
 * settings — hence also the KSafe-persisted shape (@Serializable), like [Credentials].
 */
@Serializable
data class SwipeSettings(
    val swipeRight: SwipeAction = SwipeAction.Archive,
    val swipeLeft: SwipeAction = SwipeAction.Delete,
)
