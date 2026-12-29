# AGENTS.md — Agentic Inbox mobile (Kotlin Multiplatform)

## Project

Native Android + iOS email client for the Agentic Inbox Cloudflare Worker backend (`SonicStar-Solutions/agentic-inbox`). One shared Kotlin Multiplatform / Compose Multiplatform codebase renders the UI on both platforms; the backend is consumed as-is.

## Layout

- `androidApp/` — thin Android shell (`AppActivity.setContent { App() }`).
- `sharedUI/` — KMP library containing all Compose UI, domain, data, navigation, and DI.
  - `src/commonMain/kotlin/.../data/network/` — Ktor client + Ktorfit API (`AgenticInboxApi.kt`), DTOs (`dto/`), error mapping (`ApiCall.kt`, `ApiException.kt`).
  - `src/commonMain/kotlin/.../data/local/` — Room KMP entities, DAOs, migrations.
  - `src/commonMain/kotlin/.../data/repository/` — offline-first repositories merging API + cache.
  - `src/commonMain/kotlin/.../domain/{model,usecase}/` — domain models and one-class-per-operation use cases.
  - `src/commonMain/kotlin/.../ui/` — screens and shared components; `navigation/` — Navigation 3 host; `di/` — Koin modules.
  - `src/commonTest/kotlin/...` — unit tests and fakes (`testutil/FakeRepositories.kt`, `FakeDaos.kt`).
- `iosApp/` — Xcode project consuming `sharedUI` as a static framework.
- `docs/DESIGN_SYSTEM.md` — UI conventions all screens follow; `CONTRIBUTING.md` — setup and PR rules.

## Commands

- `./gradlew :sharedUI:testAndroidHostTest` — shared unit tests on the local JVM (main CI test suite)
- `./gradlew :androidApp:compileDebugKotlin` — compile the Android app (CI check)
- `./gradlew :androidApp:installDebug` — debug build on a connected device/emulator
- iOS builds run from `iosApp/iosApp.xcodeproj` on macOS (not available in Linux CI)

## Architecture and conventions

- **Pattern:** Each screen is a `Screen` composable backed by a `ViewModel` exposing a single `StateFlow<UiState>`. ViewModels call use cases; use cases call repositories; repositories merge the Ktor API with the Room cache.
- **TDD:** New behavior starts with a failing test in `sharedUI/src/commonTest`. ViewModels are tested against fakes in `testutil/FakeRepositories.kt`; extract logic that would otherwise need Compose UI tests into plain testable functions. Pure visual changes have no test surface — say so and include screenshots.
- **Design system:** Follow `docs/DESIGN_SYSTEM.md`: token-only colors from `MaterialTheme`/theme tokens (no hardcoded colors, alphas, or ad-hoc sizes), shared `StatusPane`/`ErrorBanner`/`InitialsAvatar` components, 48dp minimum touch targets, and established list conventions. Adaptive layouts measure against the shared `WindowWidthClass` breakpoints (600dp / 840dp) — do not invent new cutoffs. If a change needs a new convention, update the doc in the same PR.
- **Backend compatibility:** The Worker backend is shared with older app versions. Use capability discovery from `GET /api/v1/config` (`features` in `ConfigDto` with safe defaults) and handle optional endpoints defensively via `safeApiCall`/`ApiException` (404/501/disabled features should degrade gracefully, never crash or render broken UI). Keep DTO fields backward-compatible (`@SerialName` names match server JSON; new optional fields need defaults). Any Room schema change needs a proper migration.
- **Networking/auth:** Cloudflare Access service-token headers are added by the Ktor client. Credentials live only in device storage and must never be logged. Keep HTML sanitization and remote-image blocking intact.
- **Dependencies:** Prefer the standard library and existing dependencies. Pre-1.0 libraries are quarantined behind a single file (see `ui/compose/AttachmentPicker.kt`). Do not hardcode AI model IDs in the app.
- **Branding:** The code is Apache 2.0, but the "Agentic Inbox" name and icon are not; do not add branding that could ship as the official app.

## Testing and review expectations

- Add or update `commonTest` tests for repository, ViewModel, formatter, and mapping changes using the existing fakes.
- Keep PRs focused and link the issue/acceptance criteria in the PR description (see `.github/pull_request_template.md`). UI changes need before/after screenshots (dark and light when color changes).
- Do not commit generated/build files, fastlane metadata, or unrelated version bumps.
- When reviewing, focus on coroutine/Flow cancellation and lifecycle, Compose state/recomposition, Android/iOS parity, serialization/API compatibility, offline/error states, and accessibility. Do not report pure style preferences already covered by project conventions.
