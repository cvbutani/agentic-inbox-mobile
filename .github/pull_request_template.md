## Summary

<!-- What changed and why? -->

## Linked issue

<!-- Link the issue this PR addresses. PR-Agent checks the PR against its acceptance criteria when available. -->
Fixes #

## Acceptance criteria

<!-- Copy the relevant criteria from the linked issue, or write N/A. -->
- [ ]

## Testing

- [ ] `./gradlew :sharedUI:testAndroidHostTest`
- [ ] `./gradlew :androidApp:compileDebugKotlin`
- [ ] iOS build checked on macOS (when `iosMain` or shared code changed)

## Screenshots / screen recording (UI changes)

<!-- Before/after on phone and tablet; include dark and light when colors change -->

## Risk and compatibility

- [ ] Backward compatible with older Worker deployments (feature flags / 404 fallbacks), or N/A
- [ ] Room database migration included for local schema changes (or N/A)
- [ ] No credentials or secrets logged or committed
- [ ] `docs/DESIGN_SYSTEM.md` updated if a new UI convention was introduced (or N/A)
