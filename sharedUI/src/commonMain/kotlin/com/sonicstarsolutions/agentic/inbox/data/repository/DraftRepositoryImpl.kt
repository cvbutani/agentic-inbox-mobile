package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.local.DraftDao
import com.sonicstarsolutions.agentic.inbox.data.local.DraftDeletionDao
import com.sonicstarsolutions.agentic.inbox.data.local.DraftDeletionEntity
import com.sonicstarsolutions.agentic.inbox.data.local.DraftEntity
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.PendingDraftDeletion
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64

class DraftRepositoryImpl(
    private val draftDao: DraftDao,
    private val deletionDao: DraftDeletionDao,
) : DraftRepository {

    override suspend fun save(draft: Draft) = draftDao.upsert(draft.toEntity())

    override suspend fun get(id: String): Draft? = draftDao.getById(id)?.toDomain()

    override fun observe(mailboxId: String): Flow<List<Draft>> =
        draftDao.observeForMailbox(mailboxId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun delete(id: String) = draftDao.deleteById(id)

    override suspend fun pendingForMailbox(mailboxId: String): List<Draft> =
        draftDao.pendingForMailbox(mailboxId).map { it.toDomain() }

    override suspend fun pendingForSync(): List<Draft> =
        draftDao.pendingForSync().map { it.toDomain() }

    override suspend fun markSynced(id: String, updatedAt: Long) = draftDao.markSynced(id, updatedAt)

    override suspend fun markSyncConflict(id: String, updatedAt: Long) = draftDao.markSyncConflict(id, updatedAt)

    override suspend fun queueDeletion(mailboxId: String, draftId: String) =
        deletionDao.upsert(DraftDeletionEntity(draftId = draftId, mailboxId = mailboxId))

    override suspend fun clearDeletion(draftId: String) = deletionDao.deleteById(draftId)

    override suspend fun pendingDeletions(mailboxId: String): List<PendingDraftDeletion> =
        deletionDao.getForMailbox(mailboxId).map { PendingDraftDeletion(it.mailboxId, it.draftId) }

    override suspend fun allPendingDeletions(): List<PendingDraftDeletion> =
        deletionDao.getAll().map { PendingDraftDeletion(it.mailboxId, it.draftId) }

    override suspend fun isDeletionQueued(draftId: String): Boolean = deletionDao.countForDraft(draftId) > 0
}

/** Files are kept with the draft row as base64 JSON, so a resumed draft always has its bytes.
 * An explicitly empty list is stored as `[]` so it stays distinguishable from a legacy row's
 * `null` (attachments unknown). */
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

private fun decodeAttachments(json: String?): List<ComposeAttachment> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val array = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
        array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val filename = obj["filename"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val mimeType = obj["mimeType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val bytes = obj["bytes"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            ComposeAttachment(filename = filename, mimeType = mimeType, bytes = Base64.decode(bytes))
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun Draft.toEntity(): DraftEntity = DraftEntity(
    id = id,
    mailboxId = mailboxId,
    to = to,
    cc = cc,
    bcc = bcc,
    subject = subject,
    body = body,
    mode = mode,
    originalEmailId = originalEmailId,
    threadId = threadId,
    updatedAt = updatedAt,
    attachmentsJson = encodeAttachments(attachments),
    serverSynced = serverSynced,
    pendingSync = pendingSync,
    syncConflict = syncConflict,
)

private fun DraftEntity.toDomain(): Draft = Draft(
    id = id,
    mailboxId = mailboxId,
    to = to,
    cc = cc,
    bcc = bcc,
    subject = subject,
    body = body,
    mode = mode,
    originalEmailId = originalEmailId,
    threadId = threadId,
    updatedAt = updatedAt,
    attachments = decodeAttachments(attachmentsJson),
    attachmentsPersisted = attachmentsJson != null,
    serverSynced = serverSynced,
    pendingSync = pendingSync,
    syncConflict = syncConflict,
)
