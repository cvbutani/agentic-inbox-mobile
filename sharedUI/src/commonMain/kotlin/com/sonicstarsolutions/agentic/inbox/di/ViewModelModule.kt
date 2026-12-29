package com.sonicstarsolutions.agentic.inbox.di

import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode
import com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeViewModel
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

val viewModelModule = module {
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
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            get(), get(), get(), get(), get(),
            mailboxId, mailboxName, domain,
        )
    }
    viewModel { (mailboxId: String, emailId: String, threadId: String?) ->
        ThreadViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), mailboxId, emailId, threadId)
    }
    // Six runtime args, one more than Koin can destructure, so they are read by position:
    // mailboxId, mode, emailId, threadId, draftId, domain (see ComposeScreen).
    viewModel { params ->
        ComposeViewModel(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            params.get<String>(0), params.get<ComposeMode>(1), params.get<String?>(2),
            params.get<String?>(3), params.get<String?>(4), params.get<String?>(5),
        )
    }
    viewModel { (mailboxId: String) -> ScheduledViewModel(get(), get(), get(), mailboxId) }
    viewModel { (mailboxId: String, domain: String?, initialQuery: String, initialFrom: String) ->
        SearchViewModel(get(), get(), get(), mailboxId, domain, initialQuery, initialFrom)
    }
}
