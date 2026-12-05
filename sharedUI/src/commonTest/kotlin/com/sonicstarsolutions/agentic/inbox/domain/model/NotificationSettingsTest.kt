package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationSettingsTest {

    @Test
    fun `notifications start off with a 30 minute default`() {
        val settings = NotificationSettings()

        assertFalse(settings.enabled)
        assertEquals(30, settings.defaultIntervalMinutes)
        assertTrue(settings.mailboxes.isEmpty())
    }

    @Test
    fun `nothing is enabled while the global switch is off, whatever a mailbox says`() {
        val settings = NotificationSettings(
            enabled = false,
            mailboxes = mapOf("a" to MailboxNotificationOverride(enabled = true)),
        )

        assertFalse(settings.isEnabledFor("a"))
        assertFalse(settings.isEnabledFor("b"))
    }

    @Test
    fun `a mailbox with no override follows the global switch`() {
        val settings = NotificationSettings(enabled = true)

        assertTrue(settings.isEnabledFor("new-mailbox"))
    }

    @Test
    fun `a mailbox can opt out while the global switch is on`() {
        val settings = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("a" to MailboxNotificationOverride(enabled = false)),
        )

        assertFalse(settings.isEnabledFor("a"))
        assertTrue(settings.isEnabledFor("b"))
    }

    @Test
    fun `a mailbox follows the default interval unless it overrides it`() {
        val settings = NotificationSettings(
            defaultIntervalMinutes = 60,
            mailboxes = mapOf("a" to MailboxNotificationOverride(intervalMinutes = 120)),
        )

        assertEquals(120, settings.intervalFor("a"))
        assertEquals(60, settings.intervalFor("b"))
    }

    @Test
    fun `an override with no interval still follows the default`() {
        val settings = NotificationSettings(
            defaultIntervalMinutes = 60,
            mailboxes = mapOf("a" to MailboxNotificationOverride(enabled = true, intervalMinutes = null)),
        )

        assertEquals(60, settings.intervalFor("a"))
    }

    @Test
    fun `no interval is shorter than the 15 minute floor of background work`() {
        val settings = NotificationSettings(
            defaultIntervalMinutes = 5,
            mailboxes = mapOf("a" to MailboxNotificationOverride(intervalMinutes = 1)),
        )

        assertEquals(15, settings.intervalFor("a"))
        assertEquals(15, settings.intervalFor("b"))
    }

    @Test
    fun `enabledMailboxes keeps only the mailboxes that opted in, in order`() {
        val settings = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("b" to MailboxNotificationOverride(enabled = false)),
        )

        assertEquals(listOf("a", "c"), settings.enabledMailboxes(listOf("a", "b", "c")))
    }

    @Test
    fun `the shortest interval is the shortest among enabled mailboxes only`() {
        val settings = NotificationSettings(
            enabled = true,
            defaultIntervalMinutes = 120,
            mailboxes = mapOf(
                "a" to MailboxNotificationOverride(intervalMinutes = 60),
                // Disabled, so its 15 minutes must not drag the schedule down.
                "b" to MailboxNotificationOverride(enabled = false, intervalMinutes = 15),
            ),
        )

        assertEquals(60, settings.shortestInterval(listOf("a", "b", "c")))
    }

    @Test
    fun `there is no shortest interval when nothing is enabled`() {
        assertNull(NotificationSettings(enabled = false).shortestInterval(listOf("a")))
        assertNull(NotificationSettings(enabled = true).shortestInterval(emptyList()))
    }

    @Test
    fun `the interval choices are the agreed list and include the default`() {
        assertEquals(listOf(15, 30, 60, 120, 240), NotificationIntervals.choices)
        assertTrue(NotificationSettings().defaultIntervalMinutes in NotificationIntervals.choices)
    }
}
