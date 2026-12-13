package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.EmailAttachment
import com.sonicstarsolutions.agentic.inbox.domain.repository.AttachmentRepository

class ReadAttachmentUseCase(
    private val repository: AttachmentRepository,
) {
    suspend operator fun invoke(mailboxId: String, emailId: String, attachment: EmailAttachment): Result<ByteArray> =
        repository.read(mailboxId, emailId, attachment)
}
