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
  Roll back the P0 commit to revert the workflow. Independent review pending.
- P1 reproduced cancelled transform publishing ERROR instead of IDLE. Regression fix under test.
- Next P1–P3, then P4–P9. Keep independent changes in separate commits.
  Update this record with checks, limitations, next action and rollback after each slice.
- P1 BaseViewModel suite green after ownership guard. Keep this patch independent of 1.2 APIs. Next P2/P3. No physical benchmark baseline yet.
- P5 isolated owner and integration guide in navigation-sessions.md. Five JVM tests passed. Host must stop old producers and reset saved stack. Revert P5 independently. P2/P3 in working tree.
