package com.sonicstarsolutions.agentic.inbox.navigation

import com.sonicstarsolutions.agentic.inbox.data.local.InMemorySharePayloadStore
import com.sonicstarsolutions.agentic.inbox.data.local.SharePayloadStore
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Carries content shared from another app from the platform entry point to the navigation host.
 * It is held until the app is signed in and has a mailbox to compose from, which on a cold start
 * is after the splash screen. Mirrors [NotificationRouter].
 *
 * Waiting and delivered payloads are persisted through [store], so a process death while the
 * compose destination is waiting in the restored back stack doesn't drop the shared content.
 */
@OptIn(ExperimentalUuidApi::class)
class ShareRouter(
    private val store: SharePayloadStore = InMemorySharePayloadStore(),
) {
    private val _pending = MutableStateFlow(store.readPending())
    val pending: StateFlow<SharePayload?> = _pending.asStateFlow()

    /** Shared payloads handed to a [Compose] destination, keyed by its `shareId`. */
    private val delivered = mutableMapOf<String, SharePayload>()

    /** A new share replaces any earlier one that hasn't been opened yet. */
    fun share(payload: SharePayload) {
        _pending.value = payload
        store.writePending(payload)
    }

    /**
     * Moves the waiting share into a [Compose] destination and returns the token to put in
     * [Compose.shareId]. The payload stays until the composer collects it with [takeDelivered].
     * Returns null when nothing is waiting.
     */
    fun deliverPending(): String? {
        val payload = _pending.value ?: return null
        val token = "share-${Uuid.random()}"
        delivered[token] = payload
        store.writeDelivered(token, payload)
        _pending.value = null
        store.writePending(null)
        return token
    }

    /** Hands the payload for [token] to its composer. A token is good for one delivery. */
    fun takeDelivered(token: String): SharePayload? {
        val payload = delivered.remove(token) ?: store.readDelivered(token)
        if (payload != null) store.removeDelivered(token)
        return payload
    }

    /** Drops the waiting share - e.g. when the user is signed out. */
    fun consume() {
        _pending.value = null
        store.writePending(null)
    }
}
