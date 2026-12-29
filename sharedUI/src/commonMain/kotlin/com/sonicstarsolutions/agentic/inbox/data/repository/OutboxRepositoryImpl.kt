package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.local.OutboxDao
import com.sonicstarsolutions.agentic.inbox.data.local.OutboxEntity
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeEmailRequest
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.domain.repository.OutboxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64

class OutboxRepositoryImpl(
    private val dao: OutboxDao,
) : OutboxRepository {

    // Attachment bytes are base64-encoded/decoded here, so mapping stays off the main thread.
    override suspend fun enqueue(message: OutboxMessage) = withContext(Dispatchers.Default) {
        dao.upsert(message.toEntity())
    }

    override fun observeForMailbox(mailboxId: String): Flow<List<OutboxMessage>> =
        dao.observeForMailbox(mailboxId)
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    override suspend fun getAll(): List<OutboxMessage> = withContext(Dispatchers.Default) {
        dao.getAll().map { it.toDomain() }
    }

    override suspend fun get(id: String): OutboxMessage? = withContext(Dispatchers.Default) {
        dao.getById(id)?.toDomain()
    }

    override suspend fun delete(id: String) = dao.deleteById(id)

    override suspend fun markFailure(id: String, error: String?, permanent: Boolean, retryAtEpochMillis: Long?) =
        dao.markFailure(id, error, permanent, retryAtEpochMillis)

    override suspend fun markAwaitingCleanup(id: String, error: String?, retryAtEpochMillis: Long?) =
        dao.markAwaitingCleanup(id, error, retryAtEpochMillis)
}

private fun encodeStrings(values: List<String>): String =
    buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }.toString()

private fun decodeStrings(json: String): List<String> =
    try {
        (Json.parseToJsonElement(json) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

private fun encodeAttachments(attachments: List<ComposeAttachment>): String =
    buildJsonArray {
        attachments.forEach { attachment ->
            add(
                buildJsonObject {
                    put("filename", JsonPrimitive(attachment.filename))
                    put("mimeType", JsonPrimitive(attachment.mimeType))
                    put("bytes", JsonPrimitive(Base64.encode(attachment.bytes)))
                },
            )
        }
    }.toString()

private fun decodeAttachments(json: String): List<ComposeAttachment> =
    try {
        val array = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
        array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val filename = obj["filename"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val mimeType = obj["mimeType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val bytes = obj["bytes"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            ComposeAttachment(filename, mimeType, Base64.decode(bytes))
        }
    } catch (_: Exception) {
        emptyList()
    }

private fun OutboxMessage.toEntity(): OutboxEntity = OutboxEntity(
    id = id,
    mailboxId = mailboxId,
    kind = kind.name,
    originalEmailId = originalEmailId,
    fromEmail = request.fromEmail,
    fromName = request.fromName,
    toJson = encodeStrings(request.to),
    ccJson = encodeStrings(request.cc),
    bccJson = encodeStrings(request.bcc),
    subject = request.subject,
    body = request.body,
    attachmentsJson = encodeAttachments(request.attachments),
    idempotencyKey = idempotencyKey,
    createdAt = createdAt,
    sourceDraftId = sourceDraftId,
    lastError = lastError,
    failedPermanently = failedPermanently,
    sendSucceeded = sendSucceeded,
    retryAtEpochMillis = retryAtEpochMillis,
)

private fun OutboxEntity.toDomain(): OutboxMessage = OutboxMessage(
    id = id,
    mailboxId = mailboxId,
    kind = when (kind) {
        "REPLY" -> OutboxKind.REPLY
        "FORWARD" -> OutboxKind.FORWARD
        else -> OutboxKind.SEND
    },
    originalEmailId = originalEmailId,
    request = ComposeEmailRequest(
        fromEmail = fromEmail,
        fromName = fromName,
        to = decodeStrings(toJson),
        cc = decodeStrings(ccJson),
        bcc = decodeStrings(bccJson),
        subject = subject,
        body = body,
        attachments = decodeAttachments(attachmentsJson),
    ),
    idempotencyKey = idempotencyKey,
    createdAt = createdAt,
    sourceDraftId = sourceDraftId,
    lastError = lastError,
    failedPermanently = failedPermanently,
    sendSucceeded = sendSucceeded,
    retryAtEpochMillis = retryAtEpochMillis,
)
