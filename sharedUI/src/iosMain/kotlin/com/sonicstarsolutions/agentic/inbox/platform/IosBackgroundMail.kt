@file:OptIn(ExperimentalForeignApi::class)

package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.domain.model.mailTargetFrom
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CheckResult
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RunBackgroundMailCheckUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.nextRunNotBefore
import com.sonicstarsolutions.agentic.inbox.navigation.NotificationRouter
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/** Must match BGTaskSchedulerPermittedIdentifiers in Info.plist, or registering it crashes. */
private const val TASK_ID = "com.sonicstarsolutions.agentic.inbox.newmail"

private const val KEY_INTERVAL = "newMail.intervalMinutes"
private const val KEY_NOT_BEFORE = "newMail.notBefore"

/**
 * Asks iOS for background app refreshes. The interval is only a floor: the system decides when,
 * and whether, a run happens. Each request runs once, so every run submits the next one.
 */
class IosNewMailScheduler : NewMailScheduler {

    private val defaults get() = NSUserDefaults.standardUserDefaults

    override fun schedule(intervalMinutes: Int) {
        val previousInterval = defaults.integerForKey(KEY_INTERVAL).toInt().takeIf { it > 0 }
        val previous = defaults.doubleForKey(KEY_NOT_BEFORE).toLong().takeIf { it > 0 }
        val now = Clock.System.now().toEpochMilliseconds()
        submit(intervalMinutes, nextRunNotBefore(now, intervalMinutes, previousInterval, previous))
    }

    /** Submits the run after this one; nothing if checks were turned off meanwhile. */
    fun scheduleNext() {
        val interval = defaults.integerForKey(KEY_INTERVAL).toInt()
        if (interval > 0) {
            submit(interval, Clock.System.now().toEpochMilliseconds() + interval * 60_000L)
        }
    }

    override fun cancel() {
        defaults.removeObjectForKey(KEY_INTERVAL)
        defaults.removeObjectForKey(KEY_NOT_BEFORE)
        BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_ID)
    }

    private fun submit(intervalMinutes: Int, notBefore: Long) {
        defaults.setInteger(intervalMinutes.toLong(), KEY_INTERVAL)
        defaults.setDouble(notBefore.toDouble(), KEY_NOT_BEFORE)
        val request = BGAppRefreshTaskRequest(identifier = TASK_ID)
        request.earliestBeginDate = NSDate.dateWithTimeIntervalSince1970(notBefore / 1000.0)
        // Fails on the simulator and when Background App Refresh is off; there is nothing to do
        // then but ask again at the next change.
        BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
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

/** Passes a tapped notification on to the app's navigation. */
private class MailNotificationDelegate(private val router: NotificationRouter) :
    NSObject(), UNUserNotificationCenterDelegateProtocol {

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        mailTargetFrom(didReceiveNotificationResponse.notification.request.content.userInfo)?.let(router::open)
        withCompletionHandler()
    }
}

// The notification center holds its delegate weakly.
private var notificationDelegate: UNUserNotificationCenterDelegateProtocol? = null

/** Must run before the app finishes launching, as both registrations require. Call once. */
fun setUpBackgroundMail() {
    val koin = KoinPlatform.getKoin()
    koin.get<IosAppVisibility>().observe()

    notificationDelegate = MailNotificationDelegate(koin.get()).also {
        UNUserNotificationCenter.currentNotificationCenter().delegate = it
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TASK_ID, usingQueue = null) { task ->
        if (task != null) runCheck(task, scope)
    }
}

private fun runCheck(task: BGTask, scope: CoroutineScope) {
    val koin = KoinPlatform.getKoin()
    // First, so a run that is cut short does not end the chain.
    koin.get<IosNewMailScheduler>().scheduleNext()

    var succeeded = false
    val job = scope.launch {
        succeeded = koin.get<RunBackgroundMailCheckUseCase>()() != CheckResult.Failed
    }
    task.expirationHandler = { job.cancel() }
    // The one place the task is completed, however the job ended.
    job.invokeOnCompletion { cause -> task.setTaskCompletedWithSuccess(cause == null && succeeded) }
}
