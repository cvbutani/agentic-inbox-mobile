package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxNotificationOverride
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.QuietHours
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNotificationSettingsStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationSettingsRepositoryImplTest {

    private fun TestScope.buildRepository(storage: InMemoryNotificationSettingsStorage) =
        NotificationSettingsRepositoryImpl(storage, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))

    @Test
    fun `nothing stored means off with the 30 minute default`() = runTest {
        val repository = buildRepository(InMemoryNotificationSettingsStorage())

        assertEquals(NotificationSettings(), repository.settings.value)
    }

    @Test
    fun `a new repository hydrates itself from storage`() = runTest {
        val stored = NotificationSettings(enabled = true, defaultIntervalMinutes = 60)

        val repository = buildRepository(InMemoryNotificationSettingsStorage(stored))

        assertEquals(stored, repository.settings.value)
    }

    @Test
    fun `current reads what is persisted, with no UI hydration needed`() = runTest {
        val stored = NotificationSettings(enabled = true, defaultIntervalMinutes = 120)
        val storage = InMemoryNotificationSettingsStorage(stored)
        val repository = NotificationSettingsRepositoryImpl(storage, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))

        storage.stored = stored.copy(defaultIntervalMinutes = 240)

        assertEquals(240, repository.current().defaultIntervalMinutes)
    }

    @Test
    fun `setEnabled persists and publishes`() = runTest {
        val storage = InMemoryNotificationSettingsStorage()
        val repository = buildRepository(storage)

        repository.setEnabled(true)

        assertTrue(repository.settings.value.enabled)
        assertEquals(listOf(NotificationSettings(enabled = true)), storage.writes)
    }

    @Test
    fun `setDefaultInterval changes only the default`() = runTest {
        val storage = InMemoryNotificationSettingsStorage(NotificationSettings(enabled = true))
        val repository = buildRepository(storage)

        repository.setDefaultInterval(120)

        assertEquals(NotificationSettings(enabled = true, defaultIntervalMinutes = 120), repository.settings.value)
        assertEquals(repository.settings.value, storage.stored)
    }

    @Test
    fun `turning one mailbox off keeps its other override`() = runTest {
        val repository = buildRepository(InMemoryNotificationSettingsStorage())
        repository.setMailboxInterval("a", 60)

        repository.setMailboxEnabled("a", false)

        assertEquals(
            MailboxNotificationOverride(enabled = false, intervalMinutes = 60),
            repository.settings.value.mailboxes["a"],
        )
    }

    @Test
    fun `a mailbox interval override leaves the mailbox enabled`() = runTest {
        val repository = buildRepository(InMemoryNotificationSettingsStorage())

        repository.setMailboxInterval("a", 240)

        assertEquals(MailboxNotificationOverride(enabled = true, intervalMinutes = 240), repository.settings.value.mailboxes["a"])
    }

    @Test
    fun `an override that is back to the defaults is dropped`() = runTest {
        val storage = InMemoryNotificationSettingsStorage()
        val repository = buildRepository(storage)
        repository.setMailboxInterval("a", 60)

        repository.setMailboxInterval("a", null)

        assertTrue(repository.settings.value.mailboxes.isEmpty())
        assertTrue(storage.stored.mailboxes.isEmpty())
    }

    @Test
    fun `forgetMailbox removes that mailbox and no other`() = runTest {
        val repository = buildRepository(InMemoryNotificationSettingsStorage())
        repository.setMailboxEnabled("a", false)
        repository.setMailboxInterval("b", 60)

        repository.forgetMailbox("a")

        assertEquals(setOf("b"), repository.settings.value.mailboxes.keys)
    }

    @Test
    fun `quiet hours default off, persist, and hydrate`() = runTest {
        val storage = InMemoryNotificationSettingsStorage()
        val repository = buildRepository(storage)

        repository.setQuietHoursEnabled(true)
        repository.setQuietHoursStart(23 * 60 + 15)
        repository.setQuietHoursEnd(6 * 60 + 45)

        val expected = QuietHours(enabled = true, startMinute = 1395, endMinute = 405)
        assertEquals(expected, repository.settings.value.quietHours)
        assertEquals(expected, storage.stored.quietHours)
        assertEquals(expected, buildRepository(storage).settings.value.quietHours)
    }

    @Test
    fun `quiet time values outside a day are clamped`() = runTest {
        val repository = buildRepository(InMemoryNotificationSettingsStorage())

        repository.setQuietHoursStart(-5)
        repository.setQuietHoursEnd(5000)

        assertEquals(0, repository.settings.value.quietHours.startMinute)
        assertEquals(1439, repository.settings.value.quietHours.endMinute)
    }
}
