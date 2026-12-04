package com.sonicstarsolutions.agentic.inbox.domain.usecase

/**
 * The entry point for each platform's background job. Such a process has shown no screen, so the
 * stored credentials have to be loaded before anything can be fetched.
 */
class RunBackgroundMailCheckUseCase(
    private val loadCredentials: LoadCredentialsUseCase,
    private val observeCredentials: ObserveCredentialsUseCase,
    private val checker: NewMailChecker,
) {
    suspend operator fun invoke(): CheckResult {
        loadCredentials()
        if (!observeCredentials().value.isComplete()) return CheckResult.Skipped
        return checker.check()
    }
}
