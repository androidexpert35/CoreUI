# Independent sections · 1.2.0 development branch

Check the resolved library before migrating. Existing 1.1.x calls still work. Keep
one screen-wide request when the data must arrive together. Different legacy keys
control scheduling but still write the same screen. A slow success can hide another
request's error.

## Migrate one section

Before, the screen owned the entire result.

```kotlin
launchUiStateUpdate(
    operationKey = "albums",
    dataFetchBlock = { repository.albums() },
    processSuccess = { rows -> home.copy(albums = rows) }
)
```

After, declare the handle once inside the ViewModel and expose only its state.

```kotlin
private val albumLoad = uiOperation<List<Album>>()
val albums = albumLoad.state

private fun refresh() {
    albumLoad.load(
        fetch = { repository.albums() },
        map = { it },
        retry = ::refresh
    )
}
```

Remove the old writer and read the flow with lifecycle-aware collection. Handle
events through the ViewModel. Render progress, retained content and retry locally.
Keep screen-wide errors in AppBaseScreen. The section uses mapErrorObject and
processErrorResource, bypassing handleError and its screen publication. An override
of either mapping hook must remain free of side effects.

| Situation | Section behavior |
|---|---|
| Refresh | Retain data and clear local error while loading |
| Replacement | Cancel the older read and discard late results |
| Explicit cancel | Restore the last settled section snapshot |
| Duplicate submission | Create the handle with UiRequestPolicy.SINGLE_FLIGHT to ignore duplicates while busy |
| Failure | Preserve prior data. Render a local retry that reads current filters |
| Expired withTimeout | A failure with retry. The error mapper receives java.util.concurrent.TimeoutException. launchUiStateUpdate still treats it as cancellation, so return a Resource.Error there |
| CPU-heavy mapping | Use loadOn(fetch = { ... }) { rows -> ... } for a pure transform on Dispatchers.Default or inject a dispatcher |
| Account change | Discard the old ViewModel and its retry closures. See [sessions](navigation-sessions.md) |

Keep fetches main-safe. The dispatcher option applies only to mapping. Call
cancel() when an explicit user action invalidates work. UI collection stopping
does not cancel the ViewModel. Avoid storing a handle globally. Use a new owner
when the business identity changes. Retry callbacks must recheck current inputs.

For optional timings pass an observer to uiOperation. Its synchronous callback
receives only an outcome and elapsed nanoseconds including mapping. An ignored
call reports zero. Do not block or initiate more work in that callback.

Run the sample's section demo, fail albums, refresh artists and retry albums.
See [ViewModel](../sample/src/main/java/com/tony/coreui/sample/presentation/feature/library/SectionsDemoViewModel.kt)
and [UI](../sample/src/main/java/com/tony/coreui/sample/presentation/feature/library/SectionsDemo.kt).
To roll back, restore the original state reader and writer together before pinning
the previous artifact.

## Required actions and process death

Use uiEffect for disposable feedback. For a required action, keep a record in
the app's durable store keyed by account and action ID. Commit the business change
and pending record together. Observe pending records only for the active account.
Perform an idempotent action using the same ID, then conditionally acknowledge
that ID for that account. A stale acknowledgement must leave newer records intact.
A database transaction and server idempotency are responsibilities of the host.

Test rotation before execution, process death after execution but before acknowledgement,
duplicate replay, stale acknowledgement and account change. A replay can occur.
Neither a saved UI flag nor a transient flow guarantees exactly-once execution.
See the [executable contract](../sample/src/test/java/com/tony/coreui/sample/RequiredActionTest.kt)
for an in-memory stand-in. Verify the persistence layer separately in the host.
