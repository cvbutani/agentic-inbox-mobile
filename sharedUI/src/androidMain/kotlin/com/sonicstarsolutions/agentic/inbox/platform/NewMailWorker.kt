package com.sonicstarsolutions.agentic.inbox.platform

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CheckResult
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RunBackgroundMailCheckUseCase
import org.koin.mp.KoinPlatform

/** The periodic background check. Koin is already up: the Application starts it. */
class NewMailWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (KoinPlatform.getKoin().get<RunBackgroundMailCheckUseCase>()()) {
            CheckResult.Failed -> Result.retry()
            // A mailbox that failed on its own is still due, so the next run picks it up.
            else -> Result.success()
        }
}
