package com.sonicstarsolutions.agentic.inbox.navigation

import com.sonicstarsolutions.agentic.inbox.data.local.InMemorySharePayloadStore
import com.sonicstarsolutions.agentic.inbox.data.local.SharePayloadStore
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Carries content shared from another app from the platform entry point to the navigation host.
 * It is held until the app is signed in and has a mailbox to compose from, which on a cold start
 * is after the splash screen. Mirrors [NotificationRouter].
 *
 * Waiting and delivered payloads are persisted through [store], so a process death while the
 * compose destination is waiting in the restored back stack doesn't drop the shared content.
 * The store is backed by keychain/encrypted preferences and payloads can be hundreds of KB, so
 * every read/write is serialized onto [ioDispatcher] instead of blocking the main thread.
 */
@OptIn(ExperimentalUuidApi::class)
class ShareRouter(
    private val store: SharePayloadStore = InMemorySharePayloadStore(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _pending = MutableStateFlow<SharePayload?>(null)
    val pending: StateFlow<SharePayload?> = _pending.asStateFlow()

    /** Shared payloads handed to a [Compose] destination, keyed by its `shareId`. */
    private val delivered = mutableMapOf<String, SharePayload>()

    /** Serializes store writes/deletes in call order so an older write cannot win a race. */
    private val storeOps = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    /** True once this process changed pending state, so a slow restore can't overwrite it. */
    private var pendingTouched = false

    init {
        // Restore runs before any queued write; a share/consume that happens while it is still
        // pending sets [pendingTouched] and wins over the old persisted value.
        storeOps.trySend {
            val persisted = runCatching { store.readPending() }.getOrNull() ?: return@trySend
            if (!pendingTouched && _pending.value == null) _pending.value = persisted
        }
        scope.launch(ioDispatcher) {
            for (op in storeOps) {
                runCatching { op() }
            }
        }
    }

    private fun enqueueStore(op: suspend () -> Unit) {
        storeOps.trySend(op)
    }

    /** A new share replaces any earlier one that hasn't been opened yet. */
    fun share(payload: SharePayload) {
        pendingTouched = true
        _pending.value = payload
        enqueueStore { store.writePending(payload) }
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
        pendingTouched = true
        _pending.value = null
        enqueueStore {
            store.writeDelivered(token, payload)
            store.writePending(null)
        }
        return token
    }

    /** Hands the payload for [token] to its composer. A token is good for one delivery. */
    suspend fun takeDelivered(token: String): SharePayload? {
        val cached = delivered.remove(token)
        if (cached != null) {
            enqueueStore { store.removeDelivered(token) }
            return cached
        }
        val restored = withContext(ioDispatcher) {
            runCatching { store.readDelivered(token) }.getOrNull()
        }
        if (restored != null) enqueueStore { store.removeDelivered(token) }
        return restored
    }

    /** Drops the waiting share - e.g. when the user is signed out. */
    fun consume() {
        pendingTouched = true
        _pending.value = null
        enqueueStore { store.writePending(null) }
    }
}
