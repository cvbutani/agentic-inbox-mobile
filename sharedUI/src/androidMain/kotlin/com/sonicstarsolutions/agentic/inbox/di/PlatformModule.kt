package com.sonicstarsolutions.agentic.inbox.di

import android.content.Context
import androidx.annotation.DrawableRes
import com.sonicstarsolutions.agentic.inbox.platform.AndroidAppBadge
import com.sonicstarsolutions.agentic.inbox.platform.AndroidNewMailNotifier
import com.sonicstarsolutions.agentic.inbox.platform.AppBadge
import com.sonicstarsolutions.agentic.inbox.platform.AppVisibility
import com.sonicstarsolutions.agentic.inbox.platform.ForegroundTracker
import com.sonicstarsolutions.agentic.inbox.platform.WorkManagerNewMailScheduler
import androidx.room.Room
import com.sonicstarsolutions.agentic.inbox.data.local.AndroidAttachmentStore
import com.sonicstarsolutions.agentic.inbox.data.local.AppDatabase
import com.sonicstarsolutions.agentic.inbox.data.local.AttachmentStore
import com.sonicstarsolutions.agentic.inbox.data.local.DATABASE_NAME
import com.sonicstarsolutions.agentic.inbox.data.local.buildWithDefaults
import com.sonicstarsolutions.agentic.inbox.platform.AndroidAppInfo
import com.sonicstarsolutions.agentic.inbox.platform.AndroidAttachmentOpener
import com.sonicstarsolutions.agentic.inbox.platform.AppInfo
import com.sonicstarsolutions.agentic.inbox.platform.AttachmentOpener
import com.sonicstarsolutions.agentic.inbox.platform.AndroidNotificationPermission
import com.sonicstarsolutions.agentic.inbox.platform.NotificationPermission
import com.sonicstarsolutions.agentic.inbox.platform.NewMailNotifier
import com.sonicstarsolutions.agentic.inbox.platform.NewMailScheduler
import eu.anifantakis.lib.ksafe.KSafe
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import org.koin.dsl.module

fun platformModule(context: Context, @DrawableRes notificationIcon: Int) = module {
    single<NewMailNotifier> { AndroidNewMailNotifier(context.applicationContext, notificationIcon) }
    single<AppBadge> { AndroidAppBadge(context.applicationContext, notificationIcon) }
    single<NewMailScheduler> { WorkManagerNewMailScheduler(context.applicationContext) }
    single { ForegroundTracker() }
    single<AppVisibility> { get<ForegroundTracker>() }
    // Engine only — the HttpClient itself (defaultRequest URL/headers, ContentNegotiation) is
    // built in commonMain's networkModule. Providing a full HttpClient here would silently
    // override that configured client (platform modules load last), which is exactly the bug
    // that sent every request to localhost.
    single<HttpClientEngine> { OkHttp.create() }
    single { KSafe(context) }
    single<AttachmentStore> { AndroidAttachmentStore(context) }
    single<AttachmentOpener> { AndroidAttachmentOpener(context) }
    single<AppInfo> { AndroidAppInfo(context) }
    single { AndroidNotificationPermission(context.applicationContext) }
    single<NotificationPermission> { get<AndroidNotificationPermission>() }
    single<AppDatabase> {
        val appContext = context.applicationContext
        Room.databaseBuilder<AppDatabase>(
            context = appContext,
            name = appContext.getDatabasePath(DATABASE_NAME).absolutePath,
        ).buildWithDefaults()
    }
}
