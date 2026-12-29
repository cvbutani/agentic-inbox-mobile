package com.sonicstarsolutions.agentic.inbox.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode

/**
 * Wraps back-stack mutations so every call site goes through the same, correct primitives
 * instead of poking [NavBackStack] directly.
 *
 * NavDisplay reads the back stack reactively on every mutation and requires it to be non-empty at
 * all times — any recomposition triggered while the list is momentarily empty crashes its scene
 * computation. Every method here is written so the list's size never drops to zero at any point,
 * not even transiently between two calls.
 */
class Navigator(val backStack: NavBackStack<NavKey>) {

    fun goTo(destination: AppDestination) {
        backStack.add(destination)
    }

    /** No-op at the root — popping the last entry would leave NavDisplay with an empty stack. */
    fun goBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    /**
     * Replaces the entire stack with a single [destination]. Trims down to one entry and then
     * overwrites it in place, rather than clear() + add(), so the list is never briefly empty.
     */
    fun replaceRoot(destination: AppDestination) {
        while (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
        backStack[0] = destination
    }

    /**
     * Shows [target] from wherever the user is, with the mailbox picker and that inbox behind it.
     * Returns false, changing nothing, while the app is still starting or signed out.
     */
    fun openMail(target: MailTarget): Boolean {
        if (backStack.any { it == Splash || it == Onboarding }) return false
        replaceRoot(MailboxPicker)
        goTo(Inbox(target.mailboxId, target.mailboxName))
        target.emailId?.let { goTo(EmailThread(target.mailboxId, it, target.threadId)) }
        return true
    }

    /**
     * Opens content shared from another app as a new message, with [shareId] carrying the
     * prefill to the composer. Laid out like [openMail]: the picker and inbox sit behind the
     * composer, so backing out lands somewhere sensible. Returns false, changing nothing, while
     * the app is still starting or signed out.
     */
    fun openShare(target: ShareTarget, shareId: String): Boolean {
        if (backStack.any { it == Splash || it == Onboarding }) return false
        replaceRoot(MailboxPicker)
        goTo(Inbox(target.mailboxId, target.mailboxName, target.domain))
        goTo(
            Compose(
                mailboxId = target.mailboxId,
                mode = ComposeMode.NEW.name,
                domain = target.domain,
                shareId = shareId,
            ),
        )
        return true
    }
}
