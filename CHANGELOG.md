# Changes

## 1.2.0 · 2026-12-28

Includes every 1.1.1 change below. No source migration is required from 1.1.x.

- Added optional independent section state, main-safe fetches with opt-in worker
  transforms and per-operation metrics. See [migration examples](doc/sections.md).
  Expired timeouts in a section become errors with retry instead of silent cancellations.
- Added [session-scoped navigation](doc/navigation-sessions.md) for hosts that change accounts.
- Added sample section retries and benchmark fixtures with 1,000 and 10,000 rows.

## 1.1.1 · Not published separately, included in 1.2.0

- Cancelled requests no longer publish fallback errors when a host error transform throws.

- Failed validation message callbacks now fall back to the standard validation
  message. A failing custom error mapper produces a generic error, preserving
  retry and the usual completion callback. Cancellation still propagates.
- The default mapper reports unavailable title and message resources separately
  to the calling ViewModel during initial mapping and locale refresh.
- Clarified the existing concurrency contract. Request policies and public
  signatures are unchanged from 1.1.0.

## 1.1.0 · 2026-12-27

This section doubles as the migration guide from 1.0.5. Review the behavioral
changes below before upgrading an application.

### Requests and error handling

Existing unkeyed calls to `launchUiStateUpdate` run to completion. Only the
latest maps and publishes its result. Older calls still report their fetch
outcome. For replaceable reads, supply a key to cancel the previous request.
Use distinct keys for independent operations. Keys do not create independent
screen models, so coordinate updates that affect the same fields.

```kotlin
launchUiStateUpdate(
    operationKey = "submit",
    policy = UiRequestPolicy.SINGLE_FLIGHT,
    retryAction = ::submit,
    dataFetchBlock = { repository.submit() },
    processSuccess = { receipt -> receipt.toUiModel() }
)
```

A single-flight operation ignores repeat requests while its key is busy. Protect
non-idempotent server writes independently. A completed request publishes state
before reporting success or failure once. Cancellation, superseded keyed reads and
ignored duplicates do not invoke completion. A failed completion callback never
replaces successful data with a request error.

The default mapper returns a stable `UiErrorCode` in `UIError.type`. Migrate any
casts to raw exceptions or domain objects. Stock messages are localized in
English and Italian. For reviewed validation copy, pass a function to
`DefaultUiErrorMapper(resolver) { validation -> approvedTextFor(validation) }`.
Return null for the generic fallback. Never pass through untrusted server text.
Call `refreshErrorStrings()` after the resolver's locale changes. Hosts own
translation of their custom messages. Override the protected `diagnostics`
property for category-only events. The default does not log exceptions.

### Navigation

Use one `NavigationManagerImpl` per host. The Compose bridge drains requests
while resumed. It serializes delivery across overlapping hosts. Requests are
held in memory for up to 30 seconds of delivery eligibility, with a limit of 32.
A full queue rejects the new request. Observe `diagnostics` for expirations,
invalid commands and rejections. Events are best effort. Persist business state
and derive required destinations from it after process recreation.

`currentRoute` reflects the confirmed destination pattern. Compare arguments
through the back-stack entry. A reset can clear history even when the target is
already visible. The standard bridge rejects opaque extras. For a custom host
use `ReliableNavigationManager.collectNavigationCommands` with a route flow and
a synchronous handler. The legacy `navigationCommands` flow is live-only.
Choose one consumption mode per manager. To adopt a serializable AndroidX
destination gradually, a custom handler can call
`controller.handleNavigationCommand(command) { route -> nativeRouteOrNull(route) }`.
Register its native type in the graph and enable serialization in the host.

Reuse the route's declared argument descriptors. Duplicate values and incompatible
descriptors now fail validation. Nullable primitive query parameters can be omitted.
Enum defaults use their names on the wire. Unknown restored names fall back to
the declared default. Keep enum names stable across obfuscated releases.
Custom codecs own escaping and must return a single encoded component.

### Compose behavior

Default loading preserves composed data while blocking interaction. Overlay
loading is informational. To hide content while loading, as in 1.0.5, use
`BaseScreenRenderPolicy(hideContentOnDefaultLoading = true)`.

System bar icons still follow the screen's bar colors by default. Hosts that
manage the bars themselves can pass `applySystemAppearance = false`. Apps
targeting API 35+ should own edge-to-edge backgrounds and insets.

A built-in dialog now dismisses before invoking its action. A supplied
`onErrorDialogDismiss` must update the host state. Without this callback the
screen handles local dismissal. When a first load fails and no data exists,
dismissal exposes a recovery screen or the supplied empty content.
`UIErrorDisplayMode.NONE` suppresses custom error screens as well.

### Build and dependency changes

Compile against Android 37.2 with minSdk 29 or later. Navigation, Compose UI,
Lifecycle ViewModel and Coroutines are visible on the consumer compile classpath.
The extended icon dependency is replaced with a local vector. The aggregate
artifact and original packages are retained. The standalone consumer uses
AGP 9.1.0 and Kotlin Compose plugin 2.3.20 as a compatibility check.
