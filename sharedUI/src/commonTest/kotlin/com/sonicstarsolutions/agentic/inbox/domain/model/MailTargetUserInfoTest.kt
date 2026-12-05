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
    fun `another notification's user info is not a mail target`() {
        assertNull(mailTargetFrom(emptyMap<Any?, Any?>()))
        assertNull(mailTargetFrom(mapOf("aps" to "x")))
    }
}
