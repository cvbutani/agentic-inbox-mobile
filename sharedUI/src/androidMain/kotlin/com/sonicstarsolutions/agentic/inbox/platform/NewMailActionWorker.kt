package com.sonicstarsolutions.agentic.inbox.platform

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction
import com.sonicstarsolutions.agentic.inbox.domain.usecase.HandleNewMailActionUseCase
import kotlin.coroutines.cancellation.CancellationException
import org.koin.mp.KoinPlatform

private const val KEY_ACTION = "action"
private const val KEY_MAILBOX_ID = "mailboxId"
private const val KEY_MAILBOX_NAME = "mailboxName"
private const val KEY_EMAIL_ID = "emailId"
private const val KEY_THREAD_ID = "threadId"
private const val KEY_IS_CONVERSATION = "isConversation"
private const val KEY_UNREAD_COUNT = "unreadCount"

/**
 * Runs Archive / Mark as read from a notification without opening the app. It is enqueued on
 * WorkManager rather than performed directly in [NewMailActionReceiver]: the work includes two
 * network round trips and a BroadcastReceiver's ~10s lifetime is too short to rely on, especially
 * with the app swiped away or on a slow connection. On failure the notification is left in place
 * so the user can try again; nothing crashes.
 */
class NewMailActionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val action = NewMailAction.fromId(inputData.getString(KEY_ACTION)) ?: return Result.failure()
        val mailboxId = inputData.getString(KEY_MAILBOX_ID) ?: return Result.failure()
        val emailId = inputData.getString(KEY_EMAIL_ID) ?: return Result.failure()
        val target = MailTarget(
            mailboxId = mailboxId,
            mailboxName = inputData.getString(KEY_MAILBOX_NAME) ?: mailboxId,
            emailId = emailId,
            threadId = inputData.getString(KEY_THREAD_ID),
            isConversation = inputData.getBoolean(KEY_IS_CONVERSATION, false),
            unreadCount = inputData.getInt(KEY_UNREAD_COUNT, 1),
        )
        val useCase = runCatching { KoinPlatform.getKoin().get<HandleNewMailActionUseCase>() }.getOrNull()
            ?: return Result.retry()
        return try {
            if (useCase(action, target).isSuccess) Result.success() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.failure()
        }
    }
}

/** Queues a notification action for reliable background execution. */
internal fun enqueueMailAction(context: Context, action: NewMailAction, target: MailTarget) {
    val emailId = target.emailId ?: return
    val request = OneTimeWorkRequestBuilder<NewMailActionWorker>()
        .setInputData(
            workDataOf(
                KEY_ACTION to action.id,
                KEY_MAILBOX_ID to target.mailboxId,
                KEY_MAILBOX_NAME to target.mailboxName,
                KEY_EMAIL_ID to emailId,
                KEY_THREAD_ID to target.threadId,
                KEY_IS_CONVERSATION to target.isConversation,
                KEY_UNREAD_COUNT to target.unreadCount,
            ),
        )
        .build()
    val workName = "mail-action:${action.id}:${target.mailboxId}:$emailId"
    WorkManager.getInstance(context.applicationContext)
        .enqueueUniqueWork(workName, ExistingWorkPolicy.KEEP, request)
}
