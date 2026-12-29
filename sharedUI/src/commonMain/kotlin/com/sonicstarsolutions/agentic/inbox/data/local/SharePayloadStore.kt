package com.sonicstarsolutions.agentic.inbox.data.local

import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SharedFile
import eu.anifantakis.lib.ksafe.KSafe
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Persistence seam for content shared into the app. The router keeps the waiting payload and the
 * payloads handed to Compose destinations here so a process death during navigation restores the
 * shared message instead of a blank composer with a dangling token.
 */
interface SharePayloadStore {
    fun readPending(): SharePayload?
    fun writePending(payload: SharePayload?)
    fun readDelivered(token: String): SharePayload?
    fun writeDelivered(token: String, payload: SharePayload)
    fun removeDelivered(token: String)
}

/** In-memory implementation for tests and the default router. */
class InMemorySharePayloadStore : SharePayloadStore {
    private var pending: SharePayload? = null
    private val delivered = mutableMapOf<String, SharePayload>()

    override fun readPending(): SharePayload? = pending
    override fun writePending(payload: SharePayload?) {
        pending = payload
    }

    override fun readDelivered(token: String): SharePayload? = delivered[token]
    override fun writeDelivered(token: String, payload: SharePayload) {
        delivered[token] = payload
    }

    override fun removeDelivered(token: String) {
        delivered.remove(token)
    }
}

/**
 * Cap on attachment bytes embedded in one persisted share. KSafe backs onto keychain/encrypted
 * preferences, which are not meant for tens of megabytes; text, subject, errors and a bounded
 * subset of small files survive process death, while large file bytes stay in memory only (and
 * are reported as not restored if the app actually restarts).
 */
internal const val MAX_PERSISTED_SHARE_FILE_BYTES = 512 * 1024

/**
 * Device-local store backed by KSafe. Only text/subject/errors and small attachments are written;
 * a share near the 25 MB limit can never stall or overflow secure storage.
 */
class KSafeSharePayloadStore(private val ksafe: KSafe) : SharePayloadStore {

    override fun readPending(): SharePayload? = runCatching {
        decodeStoredShare(ksafe.getDirect(KEY_PENDING, ""))
    }.getOrNull()

    override fun writePending(payload: SharePayload?) {
        runCatching {
            if (payload == null) {
                ksafe.deleteDirect(KEY_PENDING)
            } else {
                ksafe.putDirect(KEY_PENDING, encodeStoredShare(payload))
            }
        }
    }

    override fun readDelivered(token: String): SharePayload? = runCatching {
        decodeStoredShare(ksafe.getDirect(deliveredKey(token), ""))
    }.getOrNull()

    override fun writeDelivered(token: String, payload: SharePayload) {
        runCatching { ksafe.putDirect(deliveredKey(token), encodeStoredShare(payload)) }
    }

    override fun removeDelivered(token: String) {
        runCatching { ksafe.deleteDirect(deliveredKey(token)) }
    }

    private fun deliveredKey(token: String): String = "$KEY_DELIVERED_PREFIX$token"

    private companion object {
        const val KEY_PENDING = "share_pending"
        const val KEY_DELIVERED_PREFIX = "share_delivered_"
    }
}

private val shareJson = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalEncodingApi::class)
internal fun encodeStoredShare(
    payload: SharePayload,
    maxFileBytes: Int = MAX_PERSISTED_SHARE_FILE_BYTES,
): String {
    var remaining = maxFileBytes
    val persistedFiles = mutableListOf<StoredShareFile>()
    val omittedFiles = mutableListOf<String>()
    for (file in payload.files) {
        if (file.bytes.size <= remaining) {
            persistedFiles += StoredShareFile(
                filename = file.filename,
                mimeType = file.mimeType,
                bytes = Base64.encode(file.bytes),
            )
            remaining -= file.bytes.size
        } else {
            omittedFiles += file.filename
        }
    }
    return shareJson.encodeToString(
        StoredShare.serializer(),
        StoredShare(
            text = payload.text,
            subject = payload.subject,
            files = persistedFiles,
            errors = payload.errors,
            omittedFiles = omittedFiles,
        ),
    )
}

@OptIn(ExperimentalEncodingApi::class)
internal fun decodeStoredShare(raw: String): SharePayload? {
    if (raw.isBlank()) return null
    return try {
        val stored = shareJson.decodeFromString(StoredShare.serializer(), raw)
        SharePayload(
            text = stored.text,
            subject = stored.subject,
            files = stored.files.map {
                SharedFile(filename = it.filename, mimeType = it.mimeType, bytes = Base64.decode(it.bytes))
            },
            errors = stored.errors + stored.omittedFiles.map {
                "Couldn't restore \"$it\" after the app restarted"
            },
        )
    } catch (_: Exception) {
        null
    }
}

@Serializable
private data class StoredShare(
    val text: String? = null,
    val subject: String? = null,
    val files: List<StoredShareFile> = emptyList(),
    val errors: List<String> = emptyList(),
    val omittedFiles: List<String> = emptyList(),
)

@Serializable
private data class StoredShareFile(
    val filename: String,
    val mimeType: String,
    val bytes: String,
)
