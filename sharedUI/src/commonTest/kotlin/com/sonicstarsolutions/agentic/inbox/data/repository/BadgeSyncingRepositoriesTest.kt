package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.BulkAction
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshAppBadgeUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeFolderRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BadgeSyncingRepositoriesTest {

    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val badge = FakeAppBadge()
    private val settings = FakeNotificationSettingsRepository(NotificationSettings(enabled = true))
    private val refreshBadge = RefreshAppBadgeUseCase(settings, state, badge)

    private fun foldersWithInbox(unread: Int, known: Boolean = true) = FakeFolderRepository().apply {
        handler = {
            Result.success(
                SystemFolders.defaults.map { folder ->
                    if (folder.id == SystemFolders.INBOX) {
                        folder.copy(unreadCount = unread, unreadCountKnown = known)
                    } else {
                        folder
                    }
                },
            )
        }
    }

    @Test
    fun `a folder load records the reported inbox count and refreshes the badge`() = runTest {
        val synced = BadgeSyncingFolderRepository(foldersWithInbox(7), state, refreshBadge)

        synced.getFolders("mb1")

        assertEquals(7, state.unreadCounts()["mb1"])
        assertEquals(7, badge.count)
    }

    @Test
    fun `an omitted inbox count does not clear a previously known badge`() = runTest {
        state.setUnreadCount("mb1", 5)
        val synced = BadgeSyncingFolderRepository(foldersWithInbox(0, known = false), state, refreshBadge)

        synced.getFolders("mb1")

        assertEquals(5, state.unreadCounts()["mb1"])
        assertEquals(emptyList(), badge.calls, "an unknown count must not touch the badge")
    }

    @Test
    fun `an unchanged inbox count does not repost the badge`() = runTest {
        state.setUnreadCount("mb1", 4)
        val synced = BadgeSyncingFolderRepository(foldersWithInbox(4), state, refreshBadge)

        synced.getFolders("mb1")

        assertEquals(4, state.unreadCounts()["mb1"])
        assertEquals(emptyList(), badge.calls)
    }

    @Test
    fun `successful email mutations resync the badge from folder counts`() = runTest {
        val folders = foldersWithInbox(4)
        val syncedFolders = BadgeSyncingFolderRepository(folders, state, refreshBadge)
        val emails = FakeEmailRepository()
        val synced = BadgeSyncingEmailRepository(emails, syncedFolders)

        synced.setRead("mb1", "e1", true)
        assertEquals(4, badge.count)
        assertEquals(1, folders.getFoldersCalls)

        folders.handler = {
            Result.success(
                SystemFolders.defaults.map { folder ->
                    if (folder.id == SystemFolders.INBOX) folder.copy(unreadCount = 2, unreadCountKnown = true) else folder
                },
            )
        }
        synced.bulkUpdate(
            mailboxId = "mb1",
            action = BulkAction.MOVE,
            emailIds = listOf("e1"),
            folderId = SystemFolders.ARCHIVE,
            labelId = null,
            conversations = emptyMap(),
            folder = null,
        )
        assertEquals(2, badge.count)
        assertEquals(2, folders.getFoldersCalls)
    }

    @Test
    fun `failed mutations and star changes do not resync the badge`() = runTest {
        val folders = foldersWithInbox(4)
        val syncedFolders = BadgeSyncingFolderRepository(folders, state, refreshBadge)
        val emails = FakeEmailRepository().apply {
            setReadResult = Result.failure(RuntimeException("offline"))
            bulkHandler = { _, ids -> com.sonicstarsolutions.agentic.inbox.domain.model.BulkOutcome(ids.toSet(), emptySet()) }
        }
        val synced = BadgeSyncingEmailRepository(emails, syncedFolders)

        synced.setRead("mb1", "e1", true)
        synced.bulkUpdate(
            mailboxId = "mb1",
            action = BulkAction.STAR,
            emailIds = listOf("e1"),
            folderId = null,
            labelId = null,
            conversations = emptyMap(),
            folder = null,
        )

        assertEquals(0, folders.getFoldersCalls)
        assertEquals(emptyList(), badge.calls)
    }
}
