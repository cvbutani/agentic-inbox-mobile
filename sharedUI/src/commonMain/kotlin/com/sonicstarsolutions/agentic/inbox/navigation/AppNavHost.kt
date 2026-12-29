package com.sonicstarsolutions.agentic.inbox.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import org.koin.compose.koinInject
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxesUseCase
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeScreen
import com.sonicstarsolutions.agentic.inbox.ui.inbox.InboxListDetailScreen
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.picker.MailboxPickerScreen
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.MailboxSettingsScreen
import com.sonicstarsolutions.agentic.inbox.ui.mailimport.MailboxImportScreen
import com.sonicstarsolutions.agentic.inbox.ui.scheduled.ScheduledScreen
import com.sonicstarsolutions.agentic.inbox.ui.onboarding.OnboardingScreen
import com.sonicstarsolutions.agentic.inbox.ui.search.SearchScreen
import com.sonicstarsolutions.agentic.inbox.ui.settings.AppSettingsScreen
import com.sonicstarsolutions.agentic.inbox.ui.splash.SplashScreen
import com.sonicstarsolutions.agentic.inbox.ui.thread.ThreadScreen

/**
 * Root Navigation 3 host.
 *
 * Every transition is an explicit callback fired by the screen that decided it — [Splash] decides
 * the one-time startup destination, [OnboardingScreen] decides when credentials are saved, and
 * [AppSettingsScreen] decides on sign-out. This host has no reactive routing logic of its own;
 * it just wires those callbacks to a [Navigator].
 */
@Composable
fun AppNavHost() {
    val backStack = rememberNavBackStack(appNavConfiguration, Splash)
    val navigator = remember(backStack) { Navigator(backStack) }

    // A tapped notification waits here until the splash screen has decided where the app opens.
    val router = koinInject<NotificationRouter>()
    val pendingMail by router.pending.collectAsState()
    LaunchedEffect(pendingMail, backStack.firstOrNull()) {
        val target = pendingMail ?: return@LaunchedEffect
        // Signed out, there is nothing the notification could open.
        if (navigator.openMail(target) || backStack.firstOrNull() == Onboarding) router.consume()
    }

    // Shared content travels the same way, but also needs a mailbox to compose from.
    val shareRouter = koinInject<ShareRouter>()
    val pendingShare by shareRouter.pending.collectAsState()
    val getMailboxes = koinInject<GetMailboxesUseCase>()
    LaunchedEffect(pendingShare, backStack.firstOrNull()) {
        if (pendingShare == null) return@LaunchedEffect
        val root = backStack.firstOrNull()
        // Signed out, there is nowhere to compose from.
        if (root == Onboarding) {
            shareRouter.consume()
            return@LaunchedEffect
        }
        // A tap while the splash screen is still deciding; retried when the root changes.
        if (root == Splash) return@LaunchedEffect
        // shareTargetFor returns null while the picker is the visible screen: its callbacks
        // deliver the share once a mailbox is chosen. After sign-in the picker is always the
        // root, so an inbox or thread pushed on top still wins.
        var target = shareTargetFor(backStack.toList(), emptyList())
        if (target == null) {
            target = shareTargetFor(backStack.toList(), getMailboxes().getOrNull().orEmpty())
        }
        // No mailboxes yet — the picker's selection opens the share once one is chosen.
        val selected = target ?: return@LaunchedEffect
        val shareId = shareRouter.deliverPending() ?: return@LaunchedEffect
        navigator.openShare(selected, shareId)
    }

    NavDisplay(
        backStack = navigator.backStack,
        onBack = { navigator.goBack() },
        entryDecorators = listOf(
            // Retains composable-saveable state (scroll positions, rememberSaveable) per entry.
            rememberSaveableStateHolderNavEntryDecorator(),
            // Scopes ViewModels (incl. Koin's koinViewModel) to the entry and clears them on pop.
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Splash> {
                SplashScreen(
                    onSignedIn = { navigator.replaceRoot(MailboxPicker) },
                    onSignedOut = { navigator.replaceRoot(Onboarding) },
                )
            }

            entry<Onboarding> {
                OnboardingScreen(onSaved = { navigator.replaceRoot(MailboxPicker) })
            }

            entry<MailboxPicker> {
                MailboxPickerScreen(
                    onMailboxSelected = { mailboxId, mailboxName ->
                        if (!openPendingShare(shareRouter, navigator, ShareTarget(mailboxId, mailboxName))) {
                            navigator.goTo(Inbox(mailboxId, mailboxName))
                        }
                    },
                    onAllInboxesSelected = { domain ->
                        val target = ShareTarget("", "All inboxes", domain)
                        if (!openPendingShare(shareRouter, navigator, target)) {
                            navigator.goTo(Inbox(mailboxId = "", mailboxName = "All inboxes", domain = domain))
                        }
                    },
                    onOpenSettings = { navigator.goTo(AppSettings) },
                )
            }

            entry<AppSettings> {
                AppSettingsScreen(
                    onBack = { navigator.goBack() },
                    onSignedOut = { navigator.replaceRoot(Onboarding) },
                )
            }

            entry<Inbox> { key ->
                InboxListDetailScreen(
                    mailboxId = key.mailboxId,
                    mailboxName = key.mailboxName,
                    domain = key.domain,
                    onSwitchMailbox = { navigator.goTo(MailboxPicker) },
                    // Only fires in the single-pane layout; on a wide window the thread opens in
                    // the detail pane and never reaches the back stack. In the domain-wide view
                    // the row says which mailbox it lives in; replies etc. stay with that mailbox.
                    onEmailSelected = { email ->
                        navigator.goTo(EmailThread(email.mailboxId.ifBlank { key.mailboxId }, email.id, email.threadId))
                    },
                    onReply = { mailboxId, emailId, threadId ->
                        navigator.goTo(Compose(mailboxId, ComposeMode.REPLY.name, emailId, threadId))
                    },
                    onReplyAll = { mailboxId, emailId, threadId ->
                        navigator.goTo(Compose(mailboxId, ComposeMode.REPLY_ALL.name, emailId, threadId))
                    },
                    onForward = { mailboxId, emailId, threadId ->
                        navigator.goTo(Compose(mailboxId, ComposeMode.FORWARD.name, emailId, threadId))
                    },
                    onEditDraft = { mailboxId, draftMessageId, threadId ->
                        navigator.goTo(Compose(mailboxId, ComposeMode.EDIT_DRAFT.name, draftMessageId, threadId))
                    },
                    onDraftSelected = { draft ->
                        // A resumed draft reopens in the mode it was written in, so a half-written
                        // reply still replies to its original message rather than becoming a new one.
                        navigator.goTo(
                            Compose(
                                mailboxId = key.mailboxId,
                                mode = draft.mode,
                                emailId = draft.originalEmailId,
                                threadId = draft.threadId,
                                draftId = draft.id,
                            ),
                        )
                    },
                    onComposeNew = {
                        navigator.goTo(Compose(mailboxId = key.mailboxId, mode = ComposeMode.NEW.name, domain = key.domain))
                    },
                    onOpenSettings = { navigator.goTo(MailboxSettings(mailboxId = key.mailboxId)) },
                    onOpenImport = { navigator.goTo(MailboxImport(mailboxId = key.mailboxId)) },
                    onOpenScheduled = { navigator.goTo(Scheduled(mailboxId = key.mailboxId)) },
                    onSearch = {
                        navigator.goTo(Search(mailboxId = key.mailboxId, domain = key.domain))
                    },
                    // Window narrowed out of the split with a conversation open — push it as a
                    // full-screen thread so the user keeps what they were reading.
                    onOpenEmailFullScreen = { mailboxId, emailId, threadId ->
                        navigator.goTo(EmailThread(mailboxId, emailId, threadId))
                    },
                    onSearchFrom = { mailboxId, address ->
                        navigator.goTo(Search(mailboxId = mailboxId, initialFrom = address))
                    },
                    onSearchFor = { mailboxId, text ->
                        navigator.goTo(Search(mailboxId = mailboxId, initialQuery = text))
                    },
                )
            }

            entry<MailboxSettings> { key ->
                MailboxSettingsScreen(
                    mailboxId = key.mailboxId,
                    onBack = { navigator.goBack() },
                    onOpenImport = { navigator.goTo(MailboxImport(mailboxId = key.mailboxId)) },
                )
            }

            entry<MailboxImport> { key ->
                MailboxImportScreen(
                    mailboxId = key.mailboxId,
                    onBack = { navigator.goBack() },
                )
            }

            entry<Scheduled> { key ->
                ScheduledScreen(mailboxId = key.mailboxId, onBack = { navigator.goBack() })
            }

            entry<Search> { key ->
                SearchScreen(
                    mailboxId = key.mailboxId,
                    domain = key.domain,
                    initialQuery = key.initialQuery,
                    initialFrom = key.initialFrom,
                    onBack = { navigator.goBack() },
                    onEmailSelected = { email ->
                        navigator.goTo(EmailThread(email.mailboxId.ifBlank { key.mailboxId }, email.id, email.threadId))
                    },
                )
            }

            entry<EmailThread> { key ->
                ThreadScreen(
                    mailboxId = key.mailboxId,
                    emailId = key.emailId,
                    threadId = key.threadId,
                    onBack = { navigator.goBack() },
                    onReply = { originalEmailId ->
                        navigator.goTo(Compose(key.mailboxId, ComposeMode.REPLY.name, originalEmailId, key.threadId))
                    },
                    onReplyAll = { originalEmailId ->
                        navigator.goTo(Compose(key.mailboxId, ComposeMode.REPLY_ALL.name, originalEmailId, key.threadId))
                    },
                    onForward = { originalEmailId ->
                        navigator.goTo(Compose(key.mailboxId, ComposeMode.FORWARD.name, originalEmailId, key.threadId))
                    },
                    onEditDraft = { draftMessageId ->
                        navigator.goTo(Compose(key.mailboxId, ComposeMode.EDIT_DRAFT.name, draftMessageId, key.threadId))
                    },
                    onSearchFrom = { address ->
                        navigator.goTo(Search(mailboxId = key.mailboxId, initialFrom = address))
                    },
                    onSearchFor = { text ->
                        navigator.goTo(Search(mailboxId = key.mailboxId, initialQuery = text))
                    },
                )
            }

            entry<Compose> { key ->
                ComposeScreen(
                    mailboxId = key.mailboxId,
                    mode = ComposeMode.valueOf(key.mode),
                    emailId = key.emailId,
                    threadId = key.threadId,
                    draftId = key.draftId,
                    domain = key.domain,
                    shareId = key.shareId,
                    onDone = { navigator.goBack() },
                    onCancel = { navigator.goBack() },
                )
            }
        },
    )
}

/** Opens a waiting share from the mailbox picker, when no mailbox was known on arrival. */
private fun openPendingShare(router: ShareRouter, navigator: Navigator, target: ShareTarget): Boolean {
    if (router.pending.value == null) return false
    if (navigator.backStack.any { it == Splash || it == Onboarding }) return false
    val shareId = router.deliverPending() ?: return false
    return navigator.openShare(target, shareId)
}
