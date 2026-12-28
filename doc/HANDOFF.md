# CoreUI handoff

Read this file first, then the active section of [the plan](implementation-plan.md).
Check branch, status and recent commits before editing. Work locally on work/coreui-roadmap.
No release, tag, remote publication or push. Starting point 621973a.

T1 high handles design, shared contracts, concurrency, security, integration and R2 review.
T2 medium handles scoped UI, documentation, ordinary fixtures and R1 review.
T3 low handles read-only inventories and log summaries. Map to the available provider.
If effort levels are unavailable, select the closest capable tier. Never downgrade risky work.

## Checkpoints

- P0 implemented. CI pins both baselines. Local comparison and legacy consumer passed.
  Negative control rejected 131 missing signatures. Rebuild historical AARs per verification.md.
  Roll back 99ab027 to revert the workflow. Independent review clear for P0/P1.
- 7c576ee is the local patch boundary before the 1.2 work. Prepare releases separately.
- P1 BaseViewModel suite green after ownership guard. Keep this patch independent of 1.2 APIs. Next P2/P3. No physical benchmark baseline yet.
- P5 isolated owner and integration guide in navigation-sessions.md. Five JVM tests passed. Host must stop old producers and reset saved stack. Revert P5 independently. P2/P3 in working tree.
- P7 benchmark fixtures 1k/10k and original refresh/cold start passed on API 37 emulator, five iterations each. Harness smoke only, before final integration. Revert this slice to remove fixtures. Physical perf comparisons outstanding.
- P5 review fixes passed all six session tests. Route retirement serialized. Reset is non-cancellable and fails closed until endSession cleanup succeeds. Revert both P5 commits together.
- P2/P3/P6 independent state, CPU mapping, outcome observer and guarded retry. New section tests passed, including superseded retries. Old contracts and both ABI checks pass. Local numeric candidate 1.2.0, unpublished. Revert sample first if rolling back APIs.
- P4 sample and section migration guide. Two device tests passed on API 37 including activity recreation and independent retry. Uses a self-contained no-argument ViewModel because the demo has no app services. Revert this slice before removing section APIs.
- P6/P7 additional checks. Replayed actions with an in-memory store only. Stress tests passed for 100 replacements, 100 host changes and concurrent route retirement. No claim about physical memory or speed. Undo test-only changes independently.
