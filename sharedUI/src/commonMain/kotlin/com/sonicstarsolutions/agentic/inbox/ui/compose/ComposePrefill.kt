package com.sonicstarsolutions.agentic.inbox.ui.compose

import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.util.EmailAddressUtils
import com.sonicstarsolutions.agentic.inbox.util.EmailTimeFormatter
import com.sonicstarsolutions.agentic.inbox.util.HtmlTextExtractor

data class PrefilledFields(
    val to: String,
    val cc: String,
    val subject: String,
    val body: String,
    val bcc: String = "",
)

/** Derives the compose screen's initial field values from the message being replied to or
 * forwarded — pure and independent of ComposeViewModel so it's directly testable. */
object ComposePrefill {

    fun forReply(
        original: EmailDetail,
        replyAll: Boolean,
        ownEmail: String,
        /** The mailbox's other addresses: they count as "me" just like [ownEmail]. */
        aliases: List<String> = emptyList(),
        signature: String? = null,
    ): PrefilledFields {
        val senderAddress = EmailAddressUtils.extractAddress(original.sender)
        // If the mailbox itself sent this message (e.g. it's the most recent message in the
        // thread, waiting on a reply), "Reply" should address it back to the original
        // recipient(s), not to the mailbox's own address.
        val ownAddresses = (listOf(ownEmail) + aliases).map { it.lowercase() }.toSet()
        val sentByMailbox = senderAddress.lowercase() in ownAddresses
        val toAddresses = if (sentByMailbox) {
            EmailAddressUtils.parseAddressList(original.recipient).ifEmpty { listOf(senderAddress) }
        } else {
            listOf(senderAddress)
        }

        val cc = if (replyAll) {
            val allParties = EmailAddressUtils.parseAddressList(original.recipient) +
                EmailAddressUtils.parseAddressList(original.cc.orEmpty()) +
                listOf(senderAddress)
            val excluded = toAddresses.map { it.lowercase() }.toSet() + ownAddresses
            allParties.filterNot { it.lowercase() in excluded }.distinct()
        } else {
            emptyList()
        }

        return PrefilledFields(
            to = toAddresses.joinToString(", "),
            cc = cc.joinToString(", "),
            subject = withPrefix(original.subject, "Re:"),
            body = quoteOriginal(original, signature),
        )
    }

    fun forForward(original: EmailDetail, signature: String? = null): PrefilledFields = PrefilledFields(
        to = "",
        cc = "",
        subject = withPrefix(original.subject, "Fwd:"),
        body = quoteOriginal(original, signature),
    )

    private fun withPrefix(subject: String, prefix: String): String {
        val trimmed = subject.trim()
        return if (trimmed.startsWith(prefix, ignoreCase = true)) trimmed else "$prefix $trimmed"
    }

    private fun quoteOriginal(original: EmailDetail, signature: String? = null): String {
        // toEditableText, not toPlainText: the quote lands in the composer's editor, where the
        // original's paragraphs should survive rather than collapse into one line.
        val plainBody = HtmlTextExtractor.toEditableText(original.body.orEmpty())
        val sigBlock = if (!signature.isNullOrBlank()) "\n\n-- \n$signature" else ""
        // Built line by line: trimIndent() on a template would be defeated by the body's own
        // lines, which carry no indentation.
        return listOf(
            sigBlock,
            "",
            "",
            "---------- Original message ----------",
            "From: ${original.sender}",
            "Date: ${EmailTimeFormatter.formatAbsolute(original.date)}",
            "Subject: ${original.subject}",
            "",
            plainBody,
        ).joinToString("\n")
    }
}
