package com.sonicstarsolutions.agentic.inbox.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationRoutingTest {

    private val message = MailTarget(mailboxId = "a", mailboxName = "Work", emailId = "e1", threadId = "t1")

    @Test
    fun `a tapped message opens its thread, with the inbox and picker behind it`() {
        val backStack = NavBackStack<NavKey>(MailboxPicker, AppSettings)

        assertTrue(Navigator(backStack).openMail(message))

        assertEquals(
            listOf(MailboxPicker, Inbox("a", "Work"), EmailThread("a", "e1", "t1")),
            backStack.toList(),
        )
    }

    @Test
    fun `a tapped summary opens the mailbox's inbox`() {
        val backStack = NavBackStack<NavKey>(MailboxPicker)

        Navigator(backStack).openMail(message.copy(emailId = null, threadId = null))

        assertEquals(listOf(MailboxPicker, Inbox("a", "Work")), backStack.toList())
    }

    @Test
    fun `waits while the app is still starting or signed out`() {
        for (root in listOf(Splash, Onboarding)) {
            val backStack = NavBackStack<NavKey>(root)

            assertFalse(Navigator(backStack).openMail(message))
            assertEquals(listOf<NavKey>(root), backStack.toList())
        }
    }

    @Test
    fun `the router holds a tap until it is consumed`() {
        val router = NotificationRouter()
        assertNull(router.pending.value)

        router.open(message)
        assertEquals(message, router.pending.value)

        router.consume()
        assertNull(router.pending.value)
    }
}
