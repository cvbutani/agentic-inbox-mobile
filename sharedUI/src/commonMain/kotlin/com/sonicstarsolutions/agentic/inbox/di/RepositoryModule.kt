package com.sonicstarsolutions.agentic.inbox.di

import com.sonicstarsolutions.agentic.inbox.data.local.KSafeCredentialsStorage
import com.sonicstarsolutions.agentic.inbox.data.repository.AttachmentRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.BadgeSyncingEmailRepository
import com.sonicstarsolutions.agentic.inbox.data.repository.BadgeSyncingFolderRepository
import com.sonicstarsolutions.agentic.inbox.data.repository.ConnectionRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.CredentialsRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.DraftRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.DraftSyncCapability
import com.sonicstarsolutions.agentic.inbox.data.repository.DraftSyncRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.ServerCapabilities
import com.sonicstarsolutions.agentic.inbox.data.repository.EmailRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.FolderRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.ContactRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.LabelRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.ScheduleRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.MailboxRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.ImportRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.ThreadRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.repository.AttachmentRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ConnectionRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.CredentialsRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftSyncRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.EmailRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.FolderRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ContactRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.LabelRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ScheduleRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.MailboxRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ThreadRepository
import com.sonicstarsolutions.agentic.inbox.data.local.KSafeLastSenderStore
import com.sonicstarsolutions.agentic.inbox.data.local.KSafeSwipeSettingsStorage
import com.sonicstarsolutions.agentic.inbox.domain.repository.LastSenderStore
import com.sonicstarsolutions.agentic.inbox.data.repository.SwipeSettingsRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.repository.SwipeSettingsRepository
import com.sonicstarsolutions.agentic.inbox.data.local.KSafeNewMailStateStorage
import com.sonicstarsolutions.agentic.inbox.data.local.KSafeNotificationSettingsStorage
import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.NotificationSettingsRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.OutboxRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.OutboxRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import eu.anifantakis.lib.ksafe.KSafe
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Unwrapped repositories for background paths that manage badge sync themselves. */
internal val RawRepository = named("raw")

val repositoryModule = module {
    single<CredentialsRepository> {
        CredentialsRepositoryImpl(
            storage = KSafeCredentialsStorage(get<KSafe>()),
            // App-lifetime scope: hydration must survive whichever screen happens to be composing.
            scope = get(),
        )
    }
    single<LastSenderStore> { KSafeLastSenderStore(get<KSafe>()) }
    single<SwipeSettingsRepository> { SwipeSettingsRepositoryImpl(KSafeSwipeSettingsStorage(get<KSafe>()), scope = get()) }
    single<NotificationSettingsRepository> {
        NotificationSettingsRepositoryImpl(KSafeNotificationSettingsStorage(get<KSafe>()), scope = get())
    }
    single<NewMailStateRepository> { NewMailStateRepositoryImpl(KSafeNewMailStateStorage(get<KSafe>())) }
    single<MailboxRepository> { MailboxRepositoryImpl(get(), get()) }
    single<FolderRepository>(qualifier = RawRepository) { FolderRepositoryImpl(get(), get()) }
    single<FolderRepository> {
        BadgeSyncingFolderRepository(get(RawRepository), get(), get())
    }
    single<EmailRepository>(qualifier = RawRepository) { EmailRepositoryImpl(get(), get()) }
    single<EmailRepository> {
        BadgeSyncingEmailRepository(get(RawRepository), get())
    }
    single<LabelRepository> { LabelRepositoryImpl(get()) }
    single<ScheduleRepository> { ScheduleRepositoryImpl(get()) }
    single<ContactRepository> { ContactRepositoryImpl(get()) }
    single<ThreadRepository> { ThreadRepositoryImpl(get()) }
    single<DraftRepository> { DraftRepositoryImpl(get(), get()) }
    single<DraftSyncCapability> { ServerCapabilities(get()) }
    single<DraftSyncRepository> { DraftSyncRepositoryImpl(get(), get()) }
    single<OutboxRepository> { OutboxRepositoryImpl(get()) }
    single<ConnectionRepository> { ConnectionRepositoryImpl(get()) }
    single<ImportRepository> { ImportRepositoryImpl(get()) }
    single<AttachmentRepository> { AttachmentRepositoryImpl(get(), get()) }
}
