package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class NewMailNoticesTest {

    private fun mail(id: String, sender: String = "Ava Chen <ava@example.com>", subject: String = "Subject $id") =
        EmailSummary(
            id = id, subject = subject, sender = sender, recipient = "a@example.dev",
            date = "2026-12-04T10:00:00Z", read = false, starred = false,
            threadId = "t-$id", folderId = "inbox", snippet = null,
        )

    private fun batch(vararg messages: EmailSummary) =
        NewMailBatch(mailboxId = "a", mailboxAddress = "a@example.dev", messages = messages.toList())

    @Test
    fun `each message names its sender and subject and says what to open`() {
        val notice = batch(mail("1")).notices().single()

        assertEquals("Ava Chen", notice.title)
        assertEquals("Subject 1", notice.text)
        assertEquals("1", notice.emailId)
        assertEquals("t-1", notice.threadId)
    }

    @Test
    fun `falls back to the address, and says when there is no subject`() {
        val notice = batch(mail("1", sender = "bare@example.com", subject = "  ")).notices().single()

        assertEquals("bare@example.com", notice.title)
        assertEquals("(no subject)", notice.text)
    }

    @Test
    fun `oldest is posted first, so the newest ends up on top`() {
        // The batch is newest first.
        val notices = batch(mail("new"), mail("old")).notices()

        assertEquals(listOf("old", "new"), notices.map { it.emailId })
    }

    @Test
    fun `more than five messages get no individual notices`() {
        val messages = Array(6) { mail("$it") }

        assertEquals(emptyList(), batch(*messages).notices())
    }

    @Test
    fun `the summary counts the messages and names the mailbox`() {
        assertEquals("1 new message", batch(mail("1")).summary().title)

        val summary = batch(*Array(12) { mail("$it") }).summary()
        assertEquals("12 new messages", summary.title)
        assertEquals("a@example.dev", summary.text)
        assertEquals(null, summary.emailId)
    }

    @Test
    fun `a conversation notice remembers that actions apply to the whole thread`() {
        val single = batch(mail("1")).notices().single()
        val conversation = batch(mail("2").copy(threadCount = 3, threadUnreadCount = 3)).notices().single()

        assertEquals(false, single.isConversation)
        assertEquals(1, single.unreadCount)
        assertEquals(true, conversation.isConversation)
        assertEquals(3, conversation.unreadCount)
        assertEquals("t-2", conversation.threadId)
    }
}
