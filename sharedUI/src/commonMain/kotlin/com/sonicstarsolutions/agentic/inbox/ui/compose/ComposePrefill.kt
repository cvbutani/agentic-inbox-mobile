package com.sonicstarsolutions.agentic.inbox.ui.compose

import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.util.EmailAddressUtils
import com.sonicstarsolutions.agentic.inbox.util.EmailTimeFormatter
import com.sonicstarsolutions.agentic.inbox.util.HtmlTextExtractor
import com.sonicstarsolutions.agentic.inbox.util.TimeFormatLabels
import com.sonicstarsolutions.agentic.inbox.util.formatPattern

data class PrefilledFields(
    val to: String,
    val cc: String,
    val subject: String,
    val body: String,
    val bcc: String = "",
)

/** Localized labels for the quoted original message block produced by [ComposePrefill]. */
data class ComposePrefillLabels(
    val originalMessage: String,
    val fromPattern: String,
    val datePattern: String,
    val subjectPattern: String,
    val timeLabels: TimeFormatLabels = TimeFormatLabels.English,
) {
    companion object {
        val English = ComposePrefillLabels(
            originalMessage = "---------- Original message ----------",
            fromPattern = "From: %1\$s",
            datePattern = "Date: %1\$s",
            subjectPattern = "Subject: %1\$s",
        )
    }
}

/** Derives the compose screen's initial field values from the message being replied to or
 * forwarded - pure and independent of ComposeViewModel so it's directly testable. */
object ComposePrefill {

    fun forReply(
        original: EmailDetail,
        replyAll: Boolean,
        ownEmail: String,
        /** The mailbox's other addresses: they count as "me" just like [ownEmail]. */
        aliases: List<String> = emptyList(),
        signature: String? = null,
        labels: ComposePrefillLabels = ComposePrefillLabels.English,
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
            body = quoteOriginal(original, signature, labels),
        )
    }

    fun forForward(
        original: EmailDetail,
        signature: String? = null,
        labels: ComposePrefillLabels = ComposePrefillLabels.English,
    ): PrefilledFields = PrefilledFields(
        to = "",
        cc = "",
        subject = withPrefix(original.subject, "Fwd:"),
        body = quoteOriginal(original, signature, labels),
    )

    private fun withPrefix(subject: String, prefix: String): String {
        val trimmed = subject.trim()
        return if (trimmed.startsWith(prefix, ignoreCase = true)) trimmed else "$prefix $trimmed"
    }

    private fun quoteOriginal(original: EmailDetail, signature: String?, labels: ComposePrefillLabels): String {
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
            labels.originalMessage,
            labels.fromPattern.formatPattern(original.sender),
            labels.datePattern.formatPattern(EmailTimeFormatter.formatAbsolute(original.date, labels = labels.timeLabels)),
            labels.subjectPattern.formatPattern(original.subject),
            "",
            plainBody,
        ).joinToString("\n")
    }
}
