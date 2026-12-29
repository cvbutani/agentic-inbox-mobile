@file:OptIn(ExperimentalForeignApi::class)

package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction
import com.sonicstarsolutions.agentic.inbox.domain.model.mailTargetFrom
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CheckResult
import com.sonicstarsolutions.agentic.inbox.domain.usecase.HandleNewMailActionUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RunBackgroundMailCheckUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.nextRunNotBefore
import com.sonicstarsolutions.agentic.inbox.navigation.NotificationRouter
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSLock
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Category identifier attached to message notifications so the system shows action buttons. */
internal const val MAIL_ACTION_CATEGORY = "mail_action"

/** Must match BGTaskSchedulerPermittedIdentifiers in Info.plist, or registering it crashes. */
private const val TASK_ID = "com.sonicstarsolutions.agentic.inbox.newmail"

private const val KEY_INTERVAL = "newMail.intervalMinutes"
private const val KEY_NOT_BEFORE = "newMail.notBefore"

/** How long iOS waits for a notification action's server work before completing regardless. */
private const val ACTION_COMPLETION_TIMEOUT_MS = 5_000L

/**
 * Asks iOS for background app refreshes. The interval is only a floor: the system decides when,
 * and whether, a run happens. Each request runs once, so every run submits the next one.
 *
 * Scheduling and cancellation are serialized by [lock]: a run that reads the stored interval
 * while the user turns notifications off must not write that interval back and re-arm a refresh
 * nobody asked for. [scheduleNext] re-checks the stored interval under the lock before it
 * submits, and [cancel] removes it under the same lock.
 */
class IosNewMailScheduler : NewMailScheduler {

    private val defaults get() = NSUserDefaults.standardUserDefaults
    private val lock = NSLock()

    override fun schedule(intervalMinutes: Int) {
        lock.lock()
        try {
            val previousInterval = defaults.integerForKey(KEY_INTERVAL).toInt().takeIf { it > 0 }
            val previous = defaults.doubleForKey(KEY_NOT_BEFORE).toLong().takeIf { it > 0 }
            val now = Clock.System.now().toEpochMilliseconds()
            submit(intervalMinutes, nextRunNotBefore(now, intervalMinutes, previousInterval, previous))
        } finally {
            lock.unlock()
        }
    }

    /** Submits the run after this one; nothing if checks were turned off meanwhile. */
    fun scheduleNext() {
        lock.lock()
        try {
            val interval = defaults.integerForKey(KEY_INTERVAL).toInt()
            if (interval > 0) {
                submit(interval, Clock.System.now().toEpochMilliseconds() + interval * 60_000L)
            }
        } finally {
            lock.unlock()
        }
    }

    override fun cancel() {
        // The task cancellation stays inside the lock: a concurrent schedule() must not be able to
        // submit a request that this cancellation then removes while the interval is still stored.
        lock.lock()
        try {
            defaults.removeObjectForKey(KEY_INTERVAL)
            defaults.removeObjectForKey(KEY_NOT_BEFORE)
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_ID)
            println("[NewMail] background refresh cancelled")
        } finally {
            lock.unlock()
        }
    }

    private fun submit(intervalMinutes: Int, notBefore: Long) {
        defaults.setInteger(intervalMinutes.toLong(), KEY_INTERVAL)
        defaults.setDouble(notBefore.toDouble(), KEY_NOT_BEFORE)
        val request = BGAppRefreshTaskRequest(identifier = TASK_ID)
        request.earliestBeginDate = NSDate.dateWithTimeIntervalSince1970(notBefore / 1000.0)
        // Fails on the simulator and when Background App Refresh is off; there is nothing to do
        // then but ask again at the next change. Capture NSError so a Mac/device test can log the
        // real reason a submission was rejected instead of guessing.
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val submitted = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error.ptr)
            if (submitted) {
                println("[NewMail] background refresh scheduled: interval=${intervalMinutes}m, earliest=$notBefore")
            } else {
                val reason = error.value?.localizedDescription ?: "unknown error"
                println("[NewMail] BGTaskScheduler rejected the refresh request: $reason")
            }
        }
    }
}

/** Active means on screen. A launch for a background task never becomes active. */
class IosAppVisibility : AppVisibility {
    // Written on the main queue, read by the check on a background one.
    @Volatile
    override var isForeground: Boolean = false
        private set

    fun observe() {
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
            isForeground = true
        }
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, NSOperationQueue.mainQueue) {
            isForeground = false
        }
    }
}

/** Passes a tapped notification to the app's navigation and runs action buttons in the background. */
private class MailNotificationDelegate(
    private val router: NotificationRouter,
    private val handleAction: HandleNewMailActionUseCase,
    private val scope: CoroutineScope,
) : NSObject(), UNUserNotificationCenterDelegateProtocol {

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        val response = didReceiveNotificationResponse
        val actionId = response.actionIdentifier
        val target = mailTargetFrom(response.notification.request.content.userInfo)
        val action = NewMailAction.fromId(actionId)
        if (target != null && action != null) {
            // Complete at most once, on the main queue. A slow network must not hold iOS's
            // notification response open: after the timeout the system gets its completion
            // handler even though the action coroutine keeps finishing in the background.
            val lock = NSLock()
            var completed = false
            val finish: () -> Unit = {
                lock.lock()
                val first = !completed
                completed = true
                lock.unlock()
                if (first) dispatch_async(dispatch_get_main_queue()) { withCompletionHandler() }
            }
            scope.launch {
                val timeout = launch {
                    delay(ACTION_COMPLETION_TIMEOUT_MS)
                    finish()
                }
                try {
                    handleAction(action, target)
                } finally {
                    timeout.cancel()
                    finish()
                }
            }
            return
        }
        if (actionId == UNNotificationDefaultActionIdentifier) {
            target?.let {
                println("[NewMail] notification tapped: mailbox=${it.mailboxId}, email=${it.emailId}, thread=${it.threadId}")
                router.open(it)
            }
        }
        withCompletionHandler()
    }
}

// The notification center holds its delegate weakly.
private var notificationDelegate: UNUserNotificationCenterDelegateProtocol? = null

private fun registerMailCategories() {
    val archive = UNNotificationAction.actionWithIdentifier(NewMailAction.ARCHIVE.id, "Archive", 0uL)
    val markRead = UNNotificationAction.actionWithIdentifier(NewMailAction.MARK_READ.id, "Mark as read", 0uL)
    val category = UNNotificationCategory.categoryWithIdentifier(
        identifier = MAIL_ACTION_CATEGORY,
        actions = listOf(archive, markRead),
        intentIdentifiers = emptyList<String>(),
        options = 0uL,
    )
    UNUserNotificationCenter.currentNotificationCenter().setNotificationCategories(setOf(category))
}

/** Must run before the app finishes launching, as both registrations require. Call once. */
fun setUpBackgroundMail() {
    val koin = KoinPlatform.getKoin()
    koin.get<IosAppVisibility>().observe()
    registerMailCategories()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    notificationDelegate = MailNotificationDelegate(koin.get(), koin.get<HandleNewMailActionUseCase>(), scope).also {
        UNUserNotificationCenter.currentNotificationCenter().delegate = it
    }

    val registered = BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TASK_ID, usingQueue = null) { task ->
        if (task != null) runCheck(task, scope)
    }
    println("[NewMail] iOS background mail registered for $TASK_ID: $registered")
}

private fun runCheck(task: BGTask, scope: CoroutineScope) {
    val koin = KoinPlatform.getKoin()
    println("[NewMail] background refresh started")
    // First, so a run that is cut short does not end the chain.
    koin.get<IosNewMailScheduler>().scheduleNext()

    var succeeded = false
    val job = scope.launch {
        succeeded = try {
            val result = koin.get<RunBackgroundMailCheckUseCase>()()
            println("[NewMail] background check finished: $result")
            result != CheckResult.Failed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Never let a failed check escape the background coroutine and crash the process.
            println("[NewMail] background check threw: $e")
            false
        }
    }
    task.expirationHandler = {
        println("[NewMail] background refresh expired before it finished")
        job.cancel()
    }
    // The one place the task is completed, however the job ended.
    job.invokeOnCompletion { cause ->
        val success = cause == null && succeeded
        println("[NewMail] background refresh completed: success=$success")
        task.setTaskCompletedWithSuccess(success)
    }
}
