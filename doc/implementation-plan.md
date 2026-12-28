# CoreUI implementation plan and migration guide for agents

Start with the [portable handoff](HANDOFF.md). Map tiers to the current provider by capability.

**Design proposal · starting point 621973a · 1.1.1 unreleased.** Only the existing APIs in [the reference](AGENTS.md) are available today. The roadmap below does not authorize publishing. Check the actual dependency version before adapting any app.

## Read one work item at a time

Start with P0. Keep the 1.1.1 patch independent of all later features. For each item record the commit, test evidence, remaining risks and next ID in the PR or handoff. Mark it done only after its acceptance checks pass. Skip completed items after verifying the evidence against the current branch.

| ID | Depends on | Owner | Deliverable and exit condition |
|---|---|---|---|
| P0 | Current patch | T1, T3 inventory | CI checks both historical ABIs and the consumer compiles. No runtime edits. |
| P1 | P0 | T1 | Freeze legacy behavior with deterministic tests and capture the benchmark baseline. |
| P2 | P1 contracts | T1 | Independent operation state in a separate implementation. A two-section test passes in both completion orders. |
| P3 | P2 | T1 | Opt-in CPU mapping and cancellation tests. Existing dispatchers stay unchanged. |
| P4 | P2 | T2 sample and docs, T1 integration | One working multi-section sample, one unchanged legacy screen, and a compiled external consumer. |
| P5 | P1 contracts | T1 | Session-bound navigation with tested invalidation and no changes required for existing hosts. |
| P6 | P1 contracts | T1 | Explicit handling of required actions and privacy-safe optional diagnostics. |
| P7 | P1 measurements, P4 | T2 measurement fixtures, T1 analysis | Repeatable performance comparison and only evidence-backed optimizations. |
| P8 | P0 | T1, T3 inventory | Dependency verification, advisory and release checks. |
| P9 | Selected items | T1 integration | Migration rehearsal, final compatibility checks and rollback instructions. |

P0 and the release checks in P8/P9 apply to 1.1.1. P1–P7 are separate candidates for 1.2.x. Ship small coherent increments. A partial feature stays off the release branch. Physical-device results are required for performance claims, not for documenting an unmeasured change.

## P0 · Protect existing applications

- In [.github/workflows/publish.yml](../.github/workflows/publish.yml) retain the existing baseline `7136744717edc70003aa22095d0ccc92f230a4af` (1.0.5 production sources) and add `633d18eec385c28a5bd5a72873e0abbee8329b21` (v1.1.0). Use separate checkout directories and immutable commit IDs. Build the candidate once. Keep both comparisons mandatory for publication and preserve read-only verification permissions.
- Run [check_abi.py](../verification/check_abi.py) against both archives. Prove the second check matters by comparing the 1.1.0 baseline against the older AAR as a negative control outside the publishing job. Expect a missing 1.1.0 API. Also check the positive comparisons. Retain the last baseline introducing public APIs when rotating pins.
- Update [verification instructions](verification.md). Keep [the existing consumer](../verification/consumer/src/main/java/com/tony/verification/Consumer.kt) compiling with unchanged calls. Add fixtures using named/default arguments, trailing lambdas, custom mappers and legacy navigation implementations. A descriptor check misses source ambiguities, Kotlin metadata and semantics.
- At release preparation only, align changelog, badge, installation snippet and numeric version. Keep the public install example on the latest published version until then.

## P1 · Pin the contract before extending it

Use `BaseViewModelTest`, `NavigationManagerImplTest`, Compose tests and the consumer. Reuse existing assertions. Fill gaps with virtual time and controlled completion gates, never wall-clock sleeps.

| Scenario | Invariant |
|---|---|
| Two unkeyed calls on one ViewModel | Both fetches can finish. Only the newest maps and publishes. A superseded fetch can still report its outcome. Cancelling the newest never revives older results. |
| Same key, latest wins | Cancel the predecessor. Ignore late success, failure and completion, including an uncooperative fetch. |
| Same key, single flight | A duplicate never starts or completes. Success, failure or cancellation releases the key. |
| Distinct legacy keys | Shared data, loading and error remain shared. Test this separately from P2. |
| Mapper, resolver or completion fails | Safe error text, preserved retry, no raw payload, no duplicate completion. Cancellation propagates. |
| Reentrant callbacks | A mapper or error transform starts another request before returning or throwing. Verify ownership again before every publication and cleanup. Exercise immediate main dispatch as well as queued dispatch. |
| Refresh, rotation and disposal | Retained content preserves scroll. Covered content rejects taps, focus and accessibility actions. Leaving the screen restores host bars. |

Before changing runtime code, capture the scenarios in P7 on the exact starting commit or its reproducible build. If hardware is unavailable, record that limitation and retain the commit for later comparison.

## P2 · Independent state by composition

A screen's existing `UIState<T>` continues to represent the whole screen. A separately created, typed operation owns exactly one section. Reuse `UIState<T>` as its snapshot initially, including retry and retained data. Avoid adding fields to public data classes or a global string-to-Any registry.

**Proposed Kotlin sketch only. Do not copy into a consumer until its resolved artifact and compiled sample expose these symbols.**

```kotlin
private val albums = uiOperation<List<AlbumCard>>()
private val artists = uiOperation<List<ArtistCard>>()

val albumState = albums.state
val artistState = artists.state

private fun refreshAlbums() = albums.load(
    fetch = { repository.albums() },
    map = { rows -> rows.map(::toCard) },
    retry = ::refreshAlbums
)
```

- Prototype an opt-in factory scoped to a ViewModel. Expose read-only `StateFlow<UIState<T>>` to the UI. Keep launch and cancellation authority private to the ViewModel. One stable handle per section per owner. Avoid creating handles in composition or per search query. No background jobs or registry entries for legacy-only screens.
- Bind to the owner's scope, mapper, resolver and diagnostics through a narrow adapter. Define which override hooks are used. Avoid invoking legacy publishing hooks that write the root state. Reuse pure mapping and policy code where tests prove equivalence. Keep the legacy request engine untouched until parity is demonstrated.
- Each handle owns its running job and generation. Serialize decisions on the main dispatcher. Register the successor before cancelling its predecessor. Check active job and generation after suspension, mapping, error handling and callbacks. Only the current owner can clear loading. Clear references on completion and owner disposal. Preserve structured cancellation.
- Default to latest-wins for section reads. Single-flight rejects repeated submissions on the same handle. Retrying targets only the failed section with current inputs. A cancelled refresh restores the previous usable snapshot. An initial cancellation returns to idle. The UI can render retained data alongside a local progress indicator or inline retry.
- Keep global loading, blocking errors and navigation explicit. For an all-or-nothing transaction aggregate results in the app and publish once. Never infer a screen-wide spinner or error from unrelated sections. Select one source of truth per field.
- Acceptance tests cover A/B success and failure in either order, both loading, simultaneous failures, cancellation of one, same-handle replacement, duplicate submit, retry after a filter change, disposal during mapping, two owner instances and an untouched parent state. Confirm stale retries cannot write to a replacement session.

## P3 · Keep CPU work off the UI thread when requested

Offer a distinct opt-in suspending transform or operation option after testing overload resolution. Keep existing `processSuccess` on its current dispatcher. Pass immutable input to the worker. Use an injectable CPU dispatcher for pure sorting and mapping. Repositories own blocking I/O. Return to main for state writes, navigation, diagnostics and completion. Do not move callbacks that read mutable UI state or call UI APIs.

Test thread ownership, exceptions, cancellation before and during processing, stale results after switching back, preservation of order and zero worker dispatch for legacy calls. Long loops must cooperate with cancellation. Compare costs for small and large inputs before enabling any new default.

## P4 · Make adoption incremental

Preserve one working single-request sample. Add two independently refreshable sections to a separate sample flow using typed events, lifecycle-aware collection and the existing app container. Keep routes and navigation in the ViewModel. Demonstrate one section failing while the other stays interactive, retry without reloading the other, screen recreation and cancellation on owner disposal. Test the screen with accessibility semantics, large text and RTL.

Update KDoc, [agent reference](AGENTS.md), [sample rules](../sample/AGENTS.md), README, changelog and consumer in the same feature change. Include the first available version, one minimal example, behavior table, before/after diff, failure case and rollback. Link published examples to compiling source. Keep a test for snippets that cannot link directly.

## P5 · Navigation across sessions

Offer a session-scoped owner as the simplest integration. Retain the same manager across rotation and replace it on logout or account switch. Stop the previous collector and producers, detach the old host and reset the relevant back stack before accepting work from the new session. Check authorization at the destination and data layer. Route arguments carry minimal identifiers.

If hosts must reuse a manager, prototype a separate opt-in invalidation capability without adding abstract methods to existing interfaces. Serialize invalidation and delivery. A clear-only operation cannot reject late producers. Bind commands to an opaque session generation, reject old producers and clear pending commands and route state. A command already handed to the platform needs explicit host reset. Keep the existing queue limit, expiry and legacy delivery contract.

Test enqueue while detached, logout followed immediately by login, a late old producer, invalidation racing with delivery, process recreation, host rotation, expired/full queues and a fresh command after reset. Require zero previous-session deliveries after the boundary. Do not mix reliable and legacy collectors.

## P6 · Effects and diagnostics

- Keep transient snackbars on the current best-effort stream. For required outcomes, demonstrate app-owned durable state with an action ID and explicit acknowledgement. Make consumers idempotent and test replay after rotation, process death between execution and acknowledgement, and account change. Server-side writes need their own idempotency strategy. Do not promise exactly-once delivery.
- First use existing diagnostic events. If more are needed, design an optional observer with a no-op default. Keep the existing public enum intact for exhaustive Kotlin callers. Count replacement, ignored duplicates, mapper fallback and timing only when enabled. Distinguish no subscribers and buffer rejection from actual user delivery. Never record routes, operation keys, user data, exception text or payloads.
- Test disabled cost, observer exceptions, redaction, cancellation, accurate event counts and multiple ViewModels sharing a mapper. If a capability adds no action beyond the sample pattern, keep it in the sample.

## P7 · Performance experiments and decision rules

Follow [measurement guidance](verification.md). Benchmark a minified build with fixed inputs on the same physical device, OS, refresh rate and compilation mode. Use at least three paired runs alternating baseline and candidate. Save JSON, traces, device conditions and build SHAs. Exclude warm-up. Report absolute values, median and variability. Use frame p95 only with enough frames. Emulator runs verify the harness only.

| Experiment | Evidence and decision |
|---|---|
| Five cold starts and twenty refreshes per run | Keep existing scenarios. Add a benchmark-only fixture without the sample's 650 ms delay. Separate fetch, mapping and presentation times. |
| 1,000 and 10,000 rows | Track CPU frame duration, overruns, allocations and mapping time. Compare main and worker mappings with identical data and outputs. |
| 100 refreshes, rapid filters, retries | Count starts, cancellations, completions, stale results and retained jobs. Use stable keys and cooperative cancellation. Apply debounce in the app only if appropriate. |
| Content retained under loading and errors | Inspect Compose stability reports, recomposition counts and traces. Test scroll, focus and accessibility after each change. Avoid speculative stability annotations. |
| 100 navigation cycles and bursts up to queue capacity | Inspect retained owners and heap after settling. Change list storage only if allocation traces justify it and ordering, expiry and concurrency tests stay green. |
| Equivalent host with and without CoreUI | Compare minified APK/DEX, resolved dependencies, startup and retained memory. Consider optional modules only if measured savings justify a migration. |

Investigate any repeatable regression beyond baseline variation before merging. Reject an optimization that loses correctness or has no reproducible benefit. Keep benchmark infrastructure separate from production behavior. Do not turn noisy emulator timings into CI thresholds.

## P8 · Build integrity

Review resolved release dependencies, advisories, licenses, action pins, wrapper checksum, publication permissions and provenance. Track an affected component with version, reachability, owner and mitigation. Pilot Gradle dependency verification separately, including the independent consumer build and CI toolchains. Validate generated checksums against trusted sources, review exceptions and test clean caches plus a rejected altered fixture before enforcement. Keep credentials outside source and logs.

## P9 · Migration checklist for an application agent

1. Read the actual resolved CoreUI version and target version, plus only the corresponding changelog sections. Verify each proposed symbol in that artifact. When it is absent, use the existing pattern or leave the call unchanged. Do not apply a repository-wide replacement.
2. Group calls by ViewModel instance, including wrappers, init, events, retry and refresh. Record file and line, read/write, overlap, affected fields, side effects, current policy and expected outcome. Verify negative search findings before relying on them.
3. Pick one vertical slice with the table below. Capture the old behavior in a test. Keep unrelated code and dependency upgrades separate. Run both completion orders, retry, cancellation and rotation. Compare UX before moving on.
4. Roll back by reverting the slice and restoring the previous binding. Pin the prior dependency only after all uses of newly introduced APIs are removed. Check for pending writes before any replay. Report changed and untouched call sites, test evidence, unresolved assumptions and the next slice.

| Situation | Smallest safe action |
|---|---|
| Serial screen with one result | Keep current calls. Upgrading 1.1.0 to 1.1.1 requires no source migration. |
| Repeated search or refresh | Use a stable key for the same replaceable operation. Do not use the query as the key. |
| Save, purchase or submit | Separate writes from refresh. Use single-flight where appropriate and preserve domain idempotency. Never assume a superseded callback proves publication. |
| Independent sections on 1.1.x | Use separate owners or explicit atomic updates to independent fields. Different request keys alone cannot isolate state. |
| Independent sections after P2 ships | Move one section at a time to an operation handle. Remove the old writer for that field. Keep a single owner of global errors. |
| All results form one transaction | Combine in the repository or use case. Publish one consistent snapshot. |
| Effect required after recreation | Derive it from durable app state. A transient effect is insufficient. |

**Local checks.** Start with the narrowest applicable suite. Before integration run the affected modules and the consumer. Use the connected tests on the supported CI matrix. The verification repository is local.

```sh
rtk gradlew :coreui:testDebugUnitTest --tests "*BaseViewModelTest"
rtk gradlew :coreui:testDebugUnitTest :coreui:lintRelease :sample:testDebugUnitTest :sample:assembleRelease :benchmark:assembleBenchmark
rtk gradlew :coreui:publishReleasePublicationToVerificationRepository
rtk gradlew -p verification/consumer assembleDebug
rtk gradlew :coreui:connectedDebugAndroidTest :sample:connectedDebugAndroidTest
```

## Agent execution protocol

Apply the user's current global rules first. The tiers below are roles. Resolve the current model mapping at dispatch. Never downgrade a risky task to save tokens.

| Role | Scope | Stop and return to coordinator |
|---|---|---|
| T3 low | Read-only inventories, paths and line numbers, test counts and failure excerpts | Any edit, design decision or review |
| T2 medium | Fully specified independent sample UI, ordinary fixtures, migration docs and R1 reviews | Public contracts, async timing, security, persistence or cross-module integration |
| T1 high | Contract decisions, concurrency, risky code and tests, hard debugging, integration and R2 review by a separate agent | An unresolved product choice or incompatible requirement |

- Default to one active slice. Delegate only when the saved reading or independent work exceeds handoff cost. Parallelize disjoint file sets after the contract is frozen. Use a single Gradle runner per checkout. A worker never changes another worker's files or publishes.
- Give each worker a fresh context with the task ID, pinned base, allowed paths, exact relevant lines, invariants, one failing example, acceptance command and exclusions. Ask for at most 180 words plus necessary failure details. No repeated repository summaries. Verify target lines before editing.
- Example assignment for T2 after P2: “P4, sample UI only. Use the accepted handles from the fixture. Show an inline retry for albums while artists stay interactive. Use typed events. Do not edit the ViewModel or library. Return changed paths, targeted test outcome and remaining risk.”
- Review the final diff after scoped tests. R0 self-check for eligible trivial changes. One independent T2 medium reviewer for R1 or T1 high reviewer for R2, including risky code or over about 400 lines. Give the reviewer the diff, paths and governing excerpts. Verify findings, rerun affected checks and record fixes. Do not lower review level by splitting a risky integration.
- Handoff format: ID, base and result SHA or working diff, files with line references, decisions, checks passed or failed, blocker, rollback and next ID. Keep one durable record per slice. Start the next worker from that record rather than a full chat transcript.
