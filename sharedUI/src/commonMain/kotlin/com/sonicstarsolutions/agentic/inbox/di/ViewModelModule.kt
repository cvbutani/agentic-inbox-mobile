package com.sonicstarsolutions.agentic.inbox.di

import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.navigation.ShareRouter
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposePrefillStrings
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeViewModel
import com.sonicstarsolutions.agentic.inbox.ui.compose.ResourceComposePrefillStrings
import com.sonicstarsolutions.agentic.inbox.ui.inbox.InboxViewModel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.picker.MailboxPickerViewModel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.MailboxNotificationsViewModel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.MailboxSettingsViewModel
import com.sonicstarsolutions.agentic.inbox.ui.settings.NotificationSettingsViewModel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SwipeSettingsViewModel
import com.sonicstarsolutions.agentic.inbox.ui.mailimport.MailboxImportViewModel
import com.sonicstarsolutions.agentic.inbox.ui.onboarding.OnboardingViewModel
import com.sonicstarsolutions.agentic.inbox.ui.scheduled.ScheduledViewModel
import com.sonicstarsolutions.agentic.inbox.ui.settings.AppSettingsViewModel
import com.sonicstarsolutions.agentic.inbox.ui.search.SearchViewModel
import com.sonicstarsolutions.agentic.inbox.ui.splash.SplashViewModel
import com.sonicstarsolutions.agentic.inbox.ui.thread.ThreadViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Reads the shared payload for [shareId] once, when its composer ViewModel is created. */
internal suspend fun consumeSharedContent(router: ShareRouter, shareId: String?): SharePayload? =
    shareId?.let { router.takeDelivered(it) }

/** Lazy one-shot loader handed to the composer so store I/O happens off the main thread. */
internal fun shareContentLoader(router: ShareRouter, shareId: String?): (suspend () -> SharePayload?)? =
    shareId?.let { id -> { consumeSharedContent(router, id) } }

val viewModelModule = module {
    single<ComposePrefillStrings> { ResourceComposePrefillStrings() }
    viewModelOf(::SplashViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::MailboxPickerViewModel)
    viewModel { (mailboxId: String) -> MailboxSettingsViewModel(get(), get(), get(), get(), mailboxId) }
    viewModel { (mailboxId: String) -> MailboxImportViewModel(get(), get(), get(), get(), get(), get(), mailboxId) }
    viewModelOf(::SwipeSettingsViewModel)
    viewModelOf(::AppSettingsViewModel)
    viewModelOf(::NotificationSettingsViewModel)
    viewModel { (mailboxId: String) -> MailboxNotificationsViewModel(get(), get(), mailboxId) }
    // Runtime args (mailboxId/mailboxName) come from the Inbox nav key via parametersOf(...);
    // the use case is injected. Destructure the ParametersHolder positionally.
    // domain is null for one mailbox and the domain's name for the merged "All inboxes" view.
    viewModel { (mailboxId: String, mailboxName: String, domain: String?) ->
        InboxViewModel(
            getEmails = get(),
            getFolders = get(),
            createFolderUseCase = get(),
            renameFolderUseCase = get(),
            deleteFolderUseCase = get(),
            setEmailStarredUseCase = get(),
            moveEmailUseCase = get(),
            deleteEmailUseCase = get(),
            bulkUpdateEmails = get(),
            getEmailsByLabel = get(),
            getLabels = get(),
            createLabelUseCase = get(),
            updateLabelUseCase = get(),
            deleteLabelUseCase = get(),
            observeLiveUpdates = get(),
            observeDraftsUseCase = get(),
            deleteDraftUseCase = get(),
            syncPendingDrafts = get(),
            observeOutbox = get(),
            processOutbox = get(),
            deleteOutbox = get(),
            getDomainEmails = get(),
            getDomainFolders = get(),
            observeDomainLiveUpdates = get(),
            markInboxSeen = get(),
            externalScope = get(),
            mailboxId = mailboxId,
            mailboxName = mailboxName,
            domain = domain,
        )
    }
    viewModel { (mailboxId: String, emailId: String, threadId: String?) ->
        ThreadViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), mailboxId, emailId, threadId)
    }
    // Seven runtime args, more than Koin can destructure, so they are read by position:
    // mailboxId, mode, emailId, threadId, draftId, domain, shareId (see ComposeScreen).
    viewModel { params ->
        ComposeViewModel(
            getMailbox = get(),
            getThread = get(),
            sendEmailUseCase = get(),
            replyEmailUseCase = get(),
            forwardEmailUseCase = get(),
            scheduleEmailUseCase = get(),
            searchContacts = get(),
            deleteEmailUseCase = get(),
            saveDraftUseCase = get(),
            getDraftUseCase = get(),
            deleteDraftUseCase = get(),
            syncDraft = get(),
            enqueueOutbox = get(),
            getMailboxes = get(),
            lastSenderStore = get(),
            readAttachment = get(),
            externalScope = get(),
            mailboxId = params.get<String>(0),
            mode = params.get<ComposeMode>(1),
            emailId = params.get<String?>(2),
            threadId = params.get<String?>(3),
            draftId = params.get<String?>(4),
            domain = params.get<String?>(5),
            // Collected once inside the ViewModel's coroutine, so a recomposition or configuration
            // change that reuses the ViewModel never needs the one-shot payload again and the
            // secure-storage read never blocks the main thread.
            takeSharedContent = if (params.size() > 6) {
                shareContentLoader(get<ShareRouter>(), params.get<String?>(6))
            } else {
                null
            },
            prefillStrings = get(),        )
    }
    viewModel { (mailboxId: String) -> ScheduledViewModel(get(), get(), get(), mailboxId) }
    viewModel { (mailboxId: String, domain: String?, initialQuery: String, initialFrom: String) ->
        SearchViewModel(get(), get(), get(), mailboxId, domain, initialQuery, initialFrom)
    }
}
