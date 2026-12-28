# CoreUI handoff

Read this file first, then the active section of [the plan](implementation-plan.md).
Check branch, status and recent commits before editing. Work locally on work/coreui-roadmap.
No release, tag, remote publication or push. Starting point 621973a.

T1 high handles design, shared contracts, concurrency, security, integration and R2 review.
T2 medium handles scoped UI, documentation, ordinary fixtures and R1 review.
T3 low handles read-only inventories and log summaries. Map to the available provider.
If effort levels are unavailable, select the closest capable tier. Never downgrade risky work.

## Resume here

The local development branch contains the new 1.2.0 APIs. The published install
example remains 1.1.0. No remote changes. Start with `git status -sb` and
`git log -10 --oneline`. The branch history is the source of truth for rollback.
If another agent sees only 621973a, it needs this local branch to resume.

1. T1 high. Push the branch when the owner agrees, then enable checksum enforcement
   as its own change with metadata generated on the Linux CI toolchain. The advisory
   review and publisher comparison are done, see
   [the results](dependency-verification.md). Confirm the remote CI run is green.
2. T2 medium. Collect paired [physical measurements](verification.md) with
   the same fixture and benchmark configuration in both builds. T1 high interprets
   traces before changing Compose, navigation storage or dispatch defaults.
3. T1 high. Decide release scope separately. For a patch use 7c576ee, not the
   development tip. Apply the 1.1.1 changelog entry for the cancellation fix on
   that release branch. Never publish from this handoff alone.

For code navigation see [the API reference](AGENTS.md). For applications see
[sections](sections.md) and [account changes](navigation-sessions.md).

## Checkpoints

- Resumed at 476996e. Section timeouts are failures with retry, no longer silent
  cancellations. The test failed before the fix. Independent T1 review clear.
  61 core JVM and 3 sample JVM tests passed. API 29 and 36 default images each passed
  13 core and 2 sample device tests on local emulators, the same matrix as CI.
  launchUiStateUpdate keeps its published behavior and still drops timeouts silently.
- Migration rehearsal in disposable clones of two real applications, one from 1.1.1
  and one from 1.0.5. Only the version changed. Both compiled against local 1.2.0 and
  their complete debug unit suites passed. No device run and no section adoption yet.

- P8 offline and fresh-cache rehearsal on c775c98. Both strict builds passed
  with forced execution after independent verification of all 79 additions.
  See [pilot evidence](dependency-verification.md). No trust files enabled.
  Never copy the local candidate directly into CI without full review.

- P9 at 98d34fe. 59 core and 3 sample JVM tests, 13 core and 2 sample Android
  tests on API 37 passed. Four macrobenchmarks completed before final integration.
  Release lint clean, minified sample built, local publication and external consumer
  built, both historical JVM comparisons had zero missing signatures. Consumer
  AGP 9.1 warns about compile SDK 37.2. No remote CI run for this branch.
- P8 inspected the 108 release runtime coordinates. POMs declared Apache 2.0
  directly or via guava-parent 26.0-android. All workflow actions pinned and
  checkout credential persistence disabled. Dependabot alerts were disabled
  (GitHub API 403). Dependency review runs on PRs. A complete advisory assessment
  and independent provenance checks remain open.

- P0 implemented. CI pins both baselines. Local comparison and legacy consumer passed.
  Negative control rejected 131 missing signatures. Rebuild historical AARs per verification.md.
  Roll back 99ab027 to revert the workflow. Independent review clear for P0/P1.
- 7c576ee is the local patch boundary before the 1.2 work. Prepare releases separately.
- P1 BaseViewModel suite green after ownership guard. Keep this patch independent of 1.2 APIs. No physical benchmark baseline yet.
- P5 isolated owner and integration guide in navigation-sessions.md. Host must stop old producers and reset saved stack. See the follow-up below.
- P7 benchmark fixtures 1k/10k and original refresh/cold start passed on API 37 emulator, five iterations each. Harness smoke only, before final integration. Revert this slice to remove fixtures. Physical perf comparisons outstanding.
- P5 review fixes passed all six session tests. Route retirement serialized. Reset is non-cancellable and fails closed until endSession cleanup succeeds. Revert both P5 commits together.
- P2/P3/P6 independent state, CPU mapping, outcome observer and guarded retry. New section tests passed, including superseded retries. Old contracts and both ABI checks pass. Local numeric candidate 1.2.0, unpublished. Revert sample first if rolling back APIs.
- P4 sample and section migration guide. Two device tests passed on API 37 including activity recreation and independent retry. Uses a self-contained no-argument ViewModel because the demo has no app services. Revert this slice before removing section APIs.
- P6/P7 additional checks. Replayed actions with an in-memory store only. Stress tests passed for 100 replacements, 100 host changes and concurrent route retirement. No claim about physical memory or speed. Undo test-only changes independently.
