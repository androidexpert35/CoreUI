# Navigation across sessions

Use one `com.tony.coreui.data.navigation.NavigationSessionOwner` per independent
navigation host. Retain it in an app-owned ViewModel across rotation. Existing
`NavigationManagerImpl` hosts can keep their current setup.

## Bind producers and the host

Start from confirmed authentication state. Run transitions on the main dispatcher
in an app scope that outlives the session. On first login with a clean stack,
`val manager = owner.replaceSession {}` creates the first manager. Inject that
specific instance into the session's ViewModels and callbacks. An asynchronous
producer that looks up `owner.manager.value` when it finishes could send an old
account's result to the next account.

Observe `owner.manager` with lifecycle-aware collection. While it is null, show
the signed-out or transition UI. For each non-null manager mount a fresh
session graph, scoped ViewModels and controller. Within that graph use
`NavigationCommandBridge(manager, navController)` once. The existing bridge
collects while resumed. Do not collect the legacy `navigationCommands` stream
alongside it. Rotation reattaches to the same manager. Pending work retains the
32-command limit and 30-second expiry.

## Switch accounts or log out

The app supplies the reset operations in this example.

```kotlin
val next = owner.replaceSession {
    previousSessionJobs.cancelAndJoin()
    detachPreviousHostAndDiscardItsBackStack()
}
startSessionProducers(next)
```

For logout call `owner.endSession { ... }` with the same cleanup. The owner
serializes transitions, removes the published manager, cancels reliable
collection and waits for any synchronous handler to finish before invoking
cleanup. A late call on the retired manager cannot reach the replacement.
The cleanup must complete before the next manager becomes available. Avoid
waiting for a transition inside its handler or calling a transition from
cleanup.

A command already handed to Android can have changed the stack. Explicitly
discard old entries, saved stacks and session ViewModels, including any
restorable controller state. A rapid transition can skip the null emission
for a slow observer. Key the host by session and ensure cleanup has completed
independently of observing null.

Once retirement starts, cleanup runs to completion even if the caller is
cancelled. Keep it bounded and independent of the cancelled caller. A queued
login waits for cleanup. If cleanup throws, including cancellation from within
the cleanup itself, the owner stays empty and `replaceSession` throws
`IllegalStateException`. Retry the full cleanup with `endSession` before
logging in again. Make that cleanup safe to repeat after partial failure.

After process recreation create a new owner. Rebuild mandatory destinations
from current app state. Pending commands are in memory only. Use minimal
identifiers in routes and verify access at both the destination and data layer.
