# Plan: new-mail notifications by background polling

Status: **All phases written. Android checked on an emulator; iOS compiles and is ready for Xcode/device verification (see the Mac / iPhone checklist in Phase 4). Device testing is with the maintainer.** All four decisions accepted as recommended
on 2026-11-30. Items marked **(verify)** are inferred from code and must be checked on a device.

## Why polling

Each user runs their own backend, so the app has no server that holds APNs/FCM keys. A relay would put a
vendor hop between the device and the user's Cloudflare account, which `PRODUCT.md` rules out. Polling keeps
everything between the device and the user's own deployment. It reuses the existing
`GET /api/v1/mailboxes/{id}/emails` call and needs **no server change**.

The trade-off is latency. Android's WorkManager honours the interval closely (15 minute floor). iOS
`BGAppRefreshTask` treats the interval as "not before" and runs when the system decides, sometimes hours
later. The UI must say so; it must not promise an interval on iOS.

## Decided behaviour

- Notifications are **off** until the user turns them on. Turning them on asks for the OS permission; if the
  user refuses, the setting stays off.
- **App Settings** holds the global switch and the default interval: **30 minutes**.
- **Mailbox Settings** can, per mailbox:
  - turn notifications off for that mailbox, or
  - override the interval ("Use default (30 min)" or a specific value).
- All of this is **device-local**. It is not part of the server's `MailboxSettings`, which syncs to the
  backend and is shared with the web client.

## Rules

- Failing test first (TDD). Most of the logic is pure commonMain code and is tested there.
- `DESIGN_SYSTEM.md` tokens, 48dp targets, no "PR #n" in commit messages.
- User-facing copy says **"Notifications"** or **"New mail alerts"**, never "push": this is the app checking
  on a schedule, and product principle 4 says to name things plainly.

## Decisions

All four were decided on 2026-11-30, as recommended.

1. **Interval choices (decided).** 15 min, 30 min (default), 1 h, 2 h, 4 h. 15 min is Android's floor;
   nothing shorter is possible in the background.
2. **Notification content (decided).** Sender and subject (they never leave the device). On Android use
   `VISIBILITY_PRIVATE` with a public version that reads "New mail", so the lock screen follows the user's
   system setting. iOS does the same through its "Show previews" setting.
3. **Many new messages (decided).** Up to 5 new messages in a mailbox show individually; more than 5 show one
   summary instead ("12 new messages in hello@example.com"). Grouped per mailbox.
4. **Android channels (decided).** One channel, "New mail", with one group per mailbox. A channel per
   mailbox would give the OS per-mailbox controls but duplicate our own setting.

## Design

### Settings model (commonMain, KSafe)

```kotlin
data class NotificationSettings(
    val enabled: Boolean = false,
    val defaultIntervalMinutes: Int = 30,
    val mailboxes: Map<String, MailboxNotificationOverride> = emptyMap(),
)

data class MailboxNotificationOverride(
    val enabled: Boolean = true,
    /** Null follows [NotificationSettings.defaultIntervalMinutes]. */
    val intervalMinutes: Int? = null,
)
```

- Stored under its own KSafe key, alongside `SwipeSettingsStorage`, behind a `NotificationSettingsStorage`
  seam with an in-memory fake for tests.
- `effectiveInterval(mailboxId)` and `enabledMailboxes(allMailboxIds)` are pure functions and get the first
  tests.
- A mailbox missing from the map uses the defaults (on, default interval), so new mailboxes are covered
  automatically.

### What counts as new mail

Each mailbox keeps a **watermark**: the newest Inbox message the user has already been told about or has seen
(received date plus id, to break ties). The watermark is stored per mailbox in KSafe.

- A check fetches page 1 of the Inbox folder, newest first, and notifies for **unread** messages newer than
  the watermark, then advances the watermark.
- The first check after notifications turn on (or a mailbox is added) **only sets the baseline**. It never
  floods the user with old mail.
- Opening a mailbox's Inbox in the app advances its watermark and clears that mailbox's notifications.
- No notifications while the app is in the foreground; the live WebSocket updates already cover that.
- Spam, Trash and other folders never notify.

### Scheduling: one job, per-mailbox due times

The app schedules **one** periodic job at the **shortest** enabled interval. Each run checks only the
mailboxes that are due (`lastCheckedAt + interval <= now`, with a few minutes of slack because the OS flexes
the timing). Example: with mailboxes at 30 min and 2 h, the job runs every 30 min and the 2 h mailbox is
checked every fourth run.

A `NotificationScheduler` (expect/actual) is rescheduled whenever the settings change, and cancelled when
notifications are off, every mailbox is off, the user signs out, or demo mode is active.

### Platform pieces

| Piece | Android | iOS |
|---|---|---|
| Background run | WorkManager `PeriodicWorkRequest`, unique name, `NetworkType.CONNECTED` | `BGAppRefreshTask`, `earliestBeginDate` = shortest interval, re-submitted at the end of each run |
| Permission | `POST_NOTIFICATIONS` runtime prompt (API 33+) | `UNUserNotificationCenter.requestAuthorization` |
| Show | `NotificationManagerCompat`, group per mailbox | `UNNotificationRequest`, `threadIdentifier` per mailbox |
| Tap | `PendingIntent` to `AppActivity` with mailbox and thread ids | `userInfo` handled by the notification-center delegate |
| Config | manifest permission, `work-runtime-ktx` dependency | `Info.plist`: `UIBackgroundModes` = `fetch`, `BGTaskSchedulerPermittedIdentifiers` |

### Koin must start outside Compose

Koin currently starts inside the `App()` composable (`KoinApplication`). A background job runs with no UI, so:

- Android gets an `Application` subclass that calls `startKoin` and is registered in the manifest.
- iOS starts Koin from `iosApp.swift` before the scene, and registers the BGTask handler there, which must
  happen before launch finishes.
- `App()` then uses the running Koin instance instead of starting its own.

This is the riskiest refactor in the plan, so it lands first, on its own, with the app behaving the same.

### Credentials in the background (verify)

The checker needs the stored backend URL and Access token while the phone is locked.

- Android: the KSafe Keystore key should be usable while locked (**verify**).
- iOS: Keychain items must use `kSecAttrAccessibleAfterFirstUnlock`, not `WhenUnlocked`, or every
  background run fails (**verify** what KSafe uses).

## Phases

### Phase 0: Koin start-up refactor (half a day)

| # | Change | Test first |
|---|---|---|
| 0.1 | Android `Application` + `startKoin`; iOS starts Koin from Swift; `App()` stops starting Koin. | `KoinInitTest`; manual launch on emulator-5554 and an iOS simulator |

Exit: the app launches and behaves as before on both platforms.

Done: commonMain `initKoin()` (idempotent, `allowOverride(false)`), `AgenticInboxApplication` on Android, and
`MainKt.setUpKoin()` called from `ComposeApp.init()` on iOS. `KoinInitTest` and the full host test suite pass,
and the debug build launches cleanly on emulator-5554. **The iOS side has not been compiled yet** (this was
done on Windows): build it in Xcode before Phase 4.

### Phase 1: Settings and checker logic, commonMain only (1-2 days)

| # | Change | Test first |
|---|---|---|
| 1.1 | `NotificationSettings`, `MailboxNotificationOverride`, storage seam, `effectiveInterval`, `enabledMailboxes`. | `NotificationSettingsTest` |
| 1.2 | Watermark store and `NewMailChecker`: due mailboxes, baseline on first run, unread and newer only, summary above the cap. | `NewMailCheckerTest` with fake repository, clock and notifier |
| 1.3 | `shortestInterval()` drives the scheduler; nothing is scheduled when off, signed out or in demo mode. | `NotificationSchedulingTest` with a fake `NotificationScheduler` |
| 1.4 | Opening a mailbox's Inbox advances its watermark and clears its notifications. | `InboxViewModelTest` |

Exit: all of this is tested without any platform code.

Done. How it landed:

- The watermark is the received time alone (no message id).
- A check reads the first 50 Inbox rows, so a summary counts at most 50.
- Sign-out stops checks, forgets watermarks and clears notifications (`StopNewMailChecksUseCase`).
- `NewMailNotifier` and `NewMailScheduler` are bound to no-ops in both platform modules until Phases 3 and 4.
- `RefreshNewMailChecksUseCase` has no caller yet: Phase 2 calls it after each settings change, and app
  start should too.
- `NewMailChecker.isAppInForeground` defaults to false; Phase 3 must supply it.
- Known gap: offline, `getEmails` answers from the cache, so the run counts as a check and the mailbox
  waits one more interval. The Android job requires a network, which covers most of it.
- `demoRepositoryModule` has the two new repositories. It was already unable to start (duplicate
  `LiveUpdates`, no `SwipeSettingsRepository` or `LastSenderStore`), and that is not fixed here.

### Phase 2: Settings UI (1 day)

| # | Change | Test first |
|---|---|---|
| 2.1 | App Settings: a "Notifications" section with the switch, then a default-interval row. Turning it on asks for permission. If permission is denied, show a row that explains this and opens the system settings. On iOS, add the note "iOS decides exactly when to check." | `AppSettingsViewModelTest` with a fake `NotificationPermission` |
| 2.2 | Mailbox Settings: a "Notifications" section with an on/off switch and an interval row ("Use default (30 min)" plus the choices). The section is disabled, with a hint, while the global switch is off. | `MailboxSettingsViewModelTest` |
| 2.3 | `NotificationPermission` expect/actual (status, request, open system settings). | Fake in commonTest |

Done. How it landed:

- Separate `NotificationSettingsViewModel` and `MailboxNotificationsViewModel`, following
  `SwipeSettingsViewModel`: device preferences apply at once, outside the mailbox form's Save.
- `NotificationPermission` is an interface bound per platform, not expect/actual. On Android the activity
  lends it the system prompt. `POST_NOTIFICATIONS` is already in the manifest.
- The iOS timing note comes from `AppInfo.backgroundTimingNote`.
- The mailbox list screen re-syncs the schedule on load, create and delete, which also covers signing in again.
- Until Phase 3 the switch saves and asks permission, but nothing is ever shown. Don't release between the two.

### Phase 3: Android (1 day)

| # | Change | Test first |
|---|---|---|
| 3.1 | `NewMailWorker` (CoroutineWorker) calls `NewMailChecker`; `WorkManagerNotificationScheduler`. | `work-testing` `TestListenableWorkerBuilder` |
| 3.2 | `AndroidNewMailNotifier`: channel, group per mailbox, private lock-screen version, tap opens the thread. | Robolectric or instrumented test of the built `Notification` |
| 3.3 | Manifest permission; deep link from intent extras into `Navigator`. | `NavigatorTest` for the deep-link entry |

Done. How it landed:

- WorkManager 2.11.2. The worker calls `RunBackgroundMailCheckUseCase`, which loads the stored
  credentials first (a background process has none); Phase 4 reuses it.
- Notice wording lives in commonMain (`NewMailBatch.notices()` and `summary()`) for iOS to reuse.
- A tap goes through `NotificationRouter` to `Navigator.openMail`, which waits for the splash screen.
- A run while the app is on screen notifies nothing but takes missing baselines. Without that the first
  periodic run was wasted and the first notification came two intervals late.
- The worker, scheduler and notifier have no automated tests: the host test setup has no Android runtime.
- Checked on emulator-5554 with demo data and a temporary one-off job: grouped notifications, tap from a
  running and a killed app, Back to the inbox. **Not checked:** a real server, a real 15 to 30 minute
  period, a locked screen, a reboot, the more-than-five summary.

Exit: on emulator-5554, new mail sent to a test mailbox shows a notification within one interval, and
tapping it opens the thread.

### Phase 4: iOS (1-2 days)

| # | Change | Test first |
|---|---|---|
| 4.1 | Register the `BGAppRefreshTask` in `iosApp.swift`, call a Kotlin entry point, re-submit on completion; `Info.plist` keys. | Manual: trigger with `e -l objc -- (void)[[BGTaskScheduler sharedScheduler] _simulateLaunchForTaskWithIdentifier:@"…"]` in the debugger |
| 4.2 | `IosNewMailNotifier` and the tap handler. | Manual on simulator |
| 4.3 | Keychain accessibility check and fix if needed. | Manual: lock the device, simulate the task, confirm the fetch succeeds |

Written, not run. How it landed:

- All of it is Kotlin in `iosMain` (`IosBackgroundMail.kt`, `IosNewMailNotifier.kt`), set up from
  `setUpKoin()`, so `iosApp.swift` did not change.
- A resubmitted request keeps its pending start time (`nextRunNotBefore`), so opening the app does not
  postpone the check.
- Keychain needs no change: KSafe's documented default is readable after first unlock
  (`requireUnlockedDevice` is off), and the app writes with the plain `put`. Confirm on a device.

Still to do on a Mac, with a **real iPhone** (the simulator rejects background task requests). The iOS
background code now prints `[NewMail] …` lines to the Xcode console for registration, scheduling, task
start/finish, notification delivery and taps, and a failed check is logged instead of escaping the
background coroutine.

#### Mac / iPhone verification checklist (issue #33)

Prerequisites: a Mac with Xcode, the `iosApp` target signing for a real device (set your team/provisioning
profile if the checked-in distribution profile is not available), an iPhone, and working app credentials
for a test mailbox. On the iPhone, turn **Settings → General → Background App Refresh** on for Agentic Inbox
and keep Low Power Mode off (it can suppress background refresh).

1. **Build and launch.** Open `iosApp/iosApp.xcodeproj`, choose the `iosApp` scheme and the iPhone, then Run.
   The app should reach the mailbox picker without crashing. A launch crash mentioning
   `BGTaskSchedulerPermittedIdentifiers` means the task identifier is missing or mismatched. To double-check
   the built bundle:
   `plutil -p ~/Library/Developer/Xcode/DerivedData/*/Build/Products/Debug-iphoneos/"Agentic Inbox.app"/Info.plist | grep -A3 -E 'BGTaskSchedulerPermittedIdentifiers|UIBackgroundModes'`
   It must contain `com.sonicstarsolutions.agentic.inbox.newmail` and `fetch`.
2. **Turn notifications on.** In App Settings, enable Notifications and allow the iOS prompt. The console
   should show `[NewMail] iOS background mail registered for com.sonicstarsolutions.agentic.inbox.newmail: true`.
   Opening the mailbox picker or changing the setting should log a scheduled refresh; if it logs
   `BGTaskScheduler rejected…`, the simulator is being used or Background App Refresh is off.
3. **Set the baseline.** Open the test mailbox's Inbox once (the first background check only records a
   baseline and must not flood old mail). Background the app (Home, not force-quit), then send a new message
   to that mailbox from another account.
4. **Simulate a background refresh.** With the app backgrounded and the debugger attached, pause and run:
   `e -l objc -- (void)[[BGTaskScheduler sharedScheduler] _simulateLaunchForTaskWithIdentifier:@"com.sonicstarsolutions.agentic.inbox.newmail"]`
   then resume. Expect console lines for `background refresh started`, `background check finished`, and
   `posted … notification(s)`, followed by a notification with the sender and subject.
5. **Tap navigation.** Tap the notification with the app in the background: the thread should open, with the
   Inbox and mailbox picker behind it. Repeat after swiping the app away (cold launch from the notification):
   it should still open the same thread. A summary notification (>5 new messages) should open the mailbox's
   Inbox instead.
6. **Locked device.** After one unlock since boot, lock the iPhone and repeat step 4 while it is locked. The
   fetch should still succeed (credentials are readable after first unlock via KSafe's Keychain defaults) and
   the notification should appear. If it fails, inspect the console for the check error and confirm the
   Keychain accessibility item is not `WhenUnlocked`.
7. **More than five messages.** Send six unread messages to the test mailbox and run a check; expect one
   summary notification ("6 new messages") rather than six individual alerts.

Record the result on issue #33 before closing it. If any step fails, capture the `[NewMail]` console output and
whether the failure is launch, scheduling, fetch/credentials or tap navigation.

### Phase 5: Docs (an hour)

- `PRODUCT.md`: replace "push notifications" in the out-of-scope list with the polling feature.
- `PRIVACY.md` and `docs/privacy.html`: replace "The App does not use push notifications" with a plain
  description: the app checks your own backend in the background; nothing goes through a third party.
- README feature list.

Done, plus `docs/index.html` and `PRODUCT.md` (which sits outside this repository). The privacy policy's
effective date is 2026-12-04; move it to the release date if that differs.

## Follow-up: notification actions, quiet hours, badge

Implemented after the phases above:

- Individual notifications offer **Archive** and **Mark as read** without opening the app. Android routes
  them through an exported=false `BroadcastReceiver`; iOS registers notification actions and handles them
  in the notification-center delegate. Both run `HandleNewMailActionUseCase`, which updates the server,
  the local Room cache, the notification itself and the icon badge.
- **Quiet hours** live in App Settings → Notifications (start/end local time, overnight windows supported;
  start equal to end is treated as an empty window). During the window notifications are posted silently
  and new-mail state/watermarks still advance.
- The **app icon badge** follows the total unread Inbox count of enabled mailboxes via `AppBadge`
  (Android: a silent low-importance notification with showBadge; iOS: `applicationIconBadgeNumber`),
  updating on checks and clearing when an Inbox is seen or the last unread action is handled.
- Repeated background authentication failures (401/403 or Cloudflare Access sign-in redirects) are
  counted in `NewMailState` and surface a quiet notice in App Settings → Notifications after two runs.

## Out of scope

- Real push (relay, FCM/APNs, UnifiedPush). If it comes later, it can feed the same `NewMailChecker` from a
  push wake-up, and polling stays as the fallback.
- Notification Reply from the notification itself.
