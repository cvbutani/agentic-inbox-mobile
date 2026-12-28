package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MailTargetUserInfoTest {

    @Test
    fun `a target survives the round trip through a notification's user info`() {
        val target = MailTarget(mailboxId = "a", mailboxName = "Work", emailId = "e1", threadId = "t1")

        assertEquals(target, mailTargetFrom(target.toUserInfo()))
    }

    @Test
    fun `a summary has no message to open`() {
        val target = MailTarget(mailboxId = "a", mailboxName = "Work")

        assertEquals(target, mailTargetFrom(target.toUserInfo()))
    }

    @Test
    fun `a conversation flag survives the round trip for notification actions`() {
        val target = MailTarget(
            mailboxId = "a",
            mailboxName = "Work",
            emailId = "e1",
            threadId = "t1",
            isConversation = true,
            unreadCount = 3,
        )

        assertEquals(target, mailTargetFrom(target.toUserInfo()))
    }

    @Test
    fun `action identifiers parse back to their action`() {
        assertEquals(NewMailAction.ARCHIVE, NewMailAction.fromId(NewMailAction.ARCHIVE.id))
        assertEquals(NewMailAction.MARK_READ, NewMailAction.fromId(NewMailAction.MARK_READ.id))
        assertNull(NewMailAction.fromId("something else"))
        assertNull(NewMailAction.fromId(null))
    }

    @Test
    fun `another notification's user info is not a mail target`() {
        assertNull(mailTargetFrom(emptyMap<Any?, Any?>()))
        assertNull(mailTargetFrom(mapOf("aps" to "x")))
    }
}
