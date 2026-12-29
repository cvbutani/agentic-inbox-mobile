package com.sonicstarsolutions.agentic.inbox.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.sonicstarsolutions.agentic.inbox.data.local.InMemorySharePayloadStore
import com.sonicstarsolutions.agentic.inbox.data.local.SharePayloadStore
import com.sonicstarsolutions.agentic.inbox.di.consumeSharedContent
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SharedFile
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ShareRoutingTest {

    private val payload = SharePayload(
        text = "Hello from another app",
        files = listOf(SharedFile("a.pdf", "application/pdf", byteArrayOf(1, 2, 3))),
    )

    /** Unconfined store work runs inline so router behavior is deterministic in unit tests. */
    private fun router(store: SharePayloadStore = InMemorySharePayloadStore()): ShareRouter =
        ShareRouter(store, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

    @Test
    fun `the router holds a share until the composer collects it`() = runTest {
        val router = router()
        assertNull(router.pending.value)

        router.share(payload)
        assertSame(payload, router.pending.value)

        val token = assertNotNull(router.deliverPending())
        assertNull(router.pending.value, "delivering clears the waiting slot")
        assertSame(payload, router.takeDelivered(token))
        assertNull(router.takeDelivered(token), "a token is good for one delivery")
    }

    @Test
    fun `a composer consumes shared content for its share id once`() = runTest {
        val router = router()
        router.share(payload)
        val token = assertNotNull(router.deliverPending())

        assertSame(payload, consumeSharedContent(router, token))
        assertNull(consumeSharedContent(router, token), "recomposition must not re-apply the share")
        assertNull(consumeSharedContent(router, null), "an ordinary compose has no share to consume")
    }

    @Test
    fun `delivering with nothing pending returns null`() {
        assertNull(router().deliverPending())
    }

    @Test
    fun `a newer share replaces an older one that has not been opened`() = runTest {
        val router = router()
        val older = SharePayload(text = "old")
        val newer = SharePayload(text = "new")

        router.share(older)
        router.share(newer)

        val token = assertNotNull(router.deliverPending())
        assertSame(newer, router.takeDelivered(token))
    }

    @Test
    fun `consume drops a waiting share`() {
        val router = router()
        router.share(payload)

        router.consume()

        assertNull(router.pending.value)
        assertNull(router.deliverPending())
    }

    @Test
    fun `pending and delivered shares survive a router restart through the payload store`() = runTest {
        val store = InMemorySharePayloadStore()
        val first = router(store)
        first.share(payload)
        val token = assertNotNull(first.deliverPending())

        // Simulate process death: a new router on the same store restores the handed-off share.
        val restored = router(store)
        val recovered = assertNotNull(restored.takeDelivered(token))
        assertEquals("Hello from another app", recovered.text)
        assertEquals(listOf("a.pdf"), recovered.files.map { it.filename })
        assertNull(restored.takeDelivered(token))
    }

    @Test
    fun `an undelivered share survives a router restart`() {
        val store = InMemorySharePayloadStore()
        router(store).share(payload)

        val restored = router(store)

        assertEquals("Hello from another app", restored.pending.value?.text)
    }

    @Test
    fun `a share opens a new message with the picker and inbox behind it`() {
        val backStack = NavBackStack<NavKey>(MailboxPicker, AppSettings)
        val target = ShareTarget(mailboxId = "a", mailboxName = "Work")

        assertTrue(Navigator(backStack).openShare(target, shareId = "share-1"))

        assertEquals(
            listOf(
                MailboxPicker,
                Inbox("a", "Work"),
                Compose(mailboxId = "a", mode = ComposeMode.NEW.name, shareId = "share-1"),
            ),
            backStack.toList(),
        )
    }

    @Test
    fun `a share from the all-inboxes composer keeps the domain on inbox and compose`() {
        val backStack = NavBackStack<NavKey>(Inbox("a", "Work"))
        val target = ShareTarget(mailboxId = "", mailboxName = "All inboxes", domain = "example.dev")

        assertTrue(Navigator(backStack).openShare(target, shareId = "s"))

        assertEquals(
            listOf(
                MailboxPicker,
                Inbox("", "All inboxes", domain = "example.dev"),
                Compose(
                    mailboxId = "",
                    mode = ComposeMode.NEW.name,
                    domain = "example.dev",
                    shareId = "s",
                ),
            ),
            backStack.toList(),
        )
    }

    @Test
    fun `a share waits while the app is still starting or signed out`() {
        for (root in listOf(Splash, Onboarding)) {
            val backStack = NavBackStack<NavKey>(root)

            assertFalse(Navigator(backStack).openShare(ShareTarget("a", "Work"), shareId = "s"))
            assertEquals(listOf<NavKey>(root), backStack.toList())
        }
    }

    @Test
    fun `a share arriving while an inbox is open composes from that mailbox`() {
        val backStack = listOf<NavKey>(MailboxPicker, Inbox("work", "Work"))
        val mailboxes = listOf(Mailbox("personal", "me@other.dev", "Personal"))

        assertEquals(
            ShareTarget(mailboxId = "work", mailboxName = "Work"),
            shareTargetFor(backStack, mailboxes),
        )
    }

    @Test
    fun `a share arriving while a thread is open above the picker composes from its inbox`() {
        // After sign-in the picker is always the root; a share while reading mail must still
        // deliver instead of waiting for the user to back out to the picker.
        val backStack = listOf<NavKey>(
            MailboxPicker,
            Inbox("work", "Work"),
            EmailThread("work", "email-1", "thread-1"),
        )

        assertEquals(
            ShareTarget(mailboxId = "work", mailboxName = "Work"),
            shareTargetFor(backStack, listOf(Mailbox("personal", "me@other.dev", "Personal"))),
        )
    }

    @Test
    fun `a share arriving on the mailbox picker waits for the users choice`() {
        val mailboxes = listOf(
            Mailbox("a", "alice@example.dev", "Alice"),
            Mailbox("b", "bob@example.dev", "Bob"),
        )

        assertNull(shareTargetFor(listOf<NavKey>(MailboxPicker), mailboxes))
        assertNull(shareTargetFor(listOf<NavKey>(MailboxPicker, AppSettings), mailboxes))
    }

    @Test
    fun `cold start with one mailbox composes from it directly`() {
        val mailboxes = listOf(Mailbox("mb1", "me@example.dev", "Me"))

        assertEquals(ShareTarget(mailboxId = "mb1", mailboxName = "Me"), shareTargetFor(emptyList(), mailboxes))
    }

    @Test
    fun `cold start with several mailboxes on one domain uses the domain composer`() {
        val mailboxes = listOf(
            Mailbox("b", "bob@example.dev", "Bob"),
            Mailbox("a", "alice@example.dev", "Alice"),
        )

        assertEquals(
            ShareTarget(mailboxId = "", mailboxName = "All inboxes", domain = "example.dev"),
            shareTargetFor(emptyList(), mailboxes),
        )
    }

    @Test
    fun `cold start across domains falls back to the first mailbox`() {
        val mailboxes = listOf(
            Mailbox("z", "zoe@other.org", "Zoe"),
            Mailbox("a", "alice@example.dev", "Alice"),
        )

        assertEquals(ShareTarget(mailboxId = "a", mailboxName = "Alice"), shareTargetFor(emptyList(), mailboxes))
    }

    @Test
    fun `no mailboxes means no target yet`() {
        assertNull(shareTargetFor(emptyList(), emptyList()))
    }
}
