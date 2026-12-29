# iOS Share Extension

The Share Extension is integrated into `iosApp/iosApp.xcodeproj`:

- Target `ShareExtension`, bundle id `com.sonicstarsolutions.agentic.inbox.ShareExtension`, built
  from this folder's `ShareViewController.swift`, `ShareProviderClassifier.swift` and `Info.plist`.
- App Groups (`group.com.sonicstarsolutions.agentic.inbox`) entitlement is configured for both
  `iosApp/iosApp.entitlements` and `ShareExtension/ShareExtension.entitlements`.
- `ShareExtension.appex` is embedded into the `iosApp` target through an **Embed Foundation
  Extensions** build phase and a target dependency.

How a share flows:

- Text/subject are forwarded in the `agenticinbox://compose?body=...&subject=...` URL.
- Files are copied into a unique per-share session folder
  `share-inbox/<session-id>/<filename>` in the App Group container, and each exact copied path is
  added to the URL as a `file=` parameter.
- `iosApp.swift` forwards the URL to `MainKt.handleShareUrl(url:)`;
  `sharedUI/src/iosMain/.../platform/IosShareIntents.kt` reads only the explicit `file=` paths,
  enforces the same 15 MB / 25 MB limits as Android, removes the files/session folder afterwards,
  and hands the result to the shared `ShareRouter` (which opens Compose prefilled, cold start or
  running).
- Because `extensionContext.open` is not guaranteed for share extensions, the extension also
  writes the compose URL to `share-inbox/pending-share.txt` in the App Group container.
  `iosApp.swift` calls `MainKt.checkPendingShare()` when the app appears or becomes active; the
  app ingests the pending URL once (deduped against `onOpenURL`) and removes session folders that
  were never claimed after 24 hours.

Provider classification lives in `ShareProviderClassifier.swift` so it can be unit-tested: a
provider is a file when it is file-backed (suggested name, file URL, or a data type) and only a
non-file provider counts as text or URL. `Tests/ShareProviderClassifierTests.swift` covers that
(a shared `.txt` attachment stays an attachment).

Signing note: the Xcode project is committed, but building for a real device still requires an
Apple Developer team/provisioning profile with the App Groups capability (and a matching profile
for the extension) on macOS. Verify the share sheet and cold/warm-start behaviour on a device or
simulator before release.
