package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NewMailStateRepositoryImplTest {

    private val storage = InMemoryNewMailStateStorage()
    private val repository = NewMailStateRepositoryImpl(storage)

    @Test
    fun `a mailbox nobody has checked has no watermark and no last check`() = runTest {
        assertNull(repository.watermark("a"))
        assertNull(repository.lastCheckedAt("a"))
    }

    @Test
    fun `the first advance sets the watermark, even to zero`() = runTest {
        repository.advanceWatermark("a", 0)

        assertEquals(0L, repository.watermark("a"))
    }

    @Test
    fun `the watermark only moves forward`() = runTest {
        repository.advanceWatermark("a", 1_000)

        repository.advanceWatermark("a", 500)
        assertEquals(1_000L, repository.watermark("a"))

        repository.advanceWatermark("a", 2_000)
        assertEquals(2_000L, repository.watermark("a"))
    }

    @Test
    fun `mailboxes keep separate watermarks and check times`() = runTest {
        repository.advanceWatermark("a", 1_000)
        repository.advanceWatermark("b", 9_000)
        repository.recordCheck("a", at = 10)

        assertEquals(1_000L, repository.watermark("a"))
        assertEquals(9_000L, repository.watermark("b"))
        assertEquals(10L, repository.lastCheckedAt("a"))
        assertNull(repository.lastCheckedAt("b"))
    }

    @Test
    fun `state survives a new repository over the same storage`() = runTest {
        repository.advanceWatermark("a", 1_000)
        repository.recordCheck("a", at = 77)

        val reopened = NewMailStateRepositoryImpl(storage)

        assertEquals(1_000L, reopened.watermark("a"))
        assertEquals(77L, reopened.lastCheckedAt("a"))
    }

    @Test
    fun `forget drops one mailbox, clear drops all`() = runTest {
        repository.advanceWatermark("a", 1)
        repository.advanceWatermark("b", 2)
        repository.recordCheck("a", at = 5)

        repository.forget("a")
        assertNull(repository.watermark("a"))
        assertNull(repository.lastCheckedAt("a"))
        assertEquals(2L, repository.watermark("b"))

        repository.clear()
        assertNull(repository.watermark("b"))
    }

    @Test
    fun `unread counts are kept per mailbox and a nudge never goes below zero`() = runTest {
        repository.setUnreadCount("a", 3)
        repository.setUnreadCount("b", 2)
        repository.adjustUnreadCount("a", -1)
        repository.adjustUnreadCount("b", -9)

        assertEquals(mapOf("a" to 2, "b" to 0), repository.unreadCounts())

        repository.forget("a")
        assertEquals(mapOf("b" to 0), repository.unreadCounts())
    }

    @Test
    fun `authentication failures accumulate and reset`() = runTest {
        repository.recordAuthFailure()
        repository.recordAuthFailure()
        assertEquals(2, repository.authFailureCount())

        repository.resetAuthFailures()
        assertEquals(0, repository.authFailureCount())

        repository.recordAuthFailure()
        repository.clear()
        assertEquals(0, repository.authFailureCount())
    }
}
