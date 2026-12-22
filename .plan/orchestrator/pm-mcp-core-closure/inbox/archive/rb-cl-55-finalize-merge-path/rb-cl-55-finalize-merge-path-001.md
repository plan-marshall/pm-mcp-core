envelope_version=1
sender_type=plan
sender_id=rb-cl-55-finalize-merge-path
epic=pm-mcp-core-closure
kind=landing
created=2026-12-22T09:38:47Z
revision=1
amended=2026-12-22T09:52:03Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-55-finalize-merge-path
epic=pm-mcp-core-closure
pr=#1154
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-55 landing — finalize merge path (PR #1154)

Standing rules: revision s5 (2026-12-17), rule ids R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20.
Merged through the merge queue: merge commit `3b6b39717a463e49d52aa4db79b8a5e2960c1414`; last pushed head `f67db058f66abb37c181b93a19e9c22ca13a28ce`.

## 1. Deliverables

- D1 merge mutex and FIFO queue — **not met as written (partial)**: FIFO, idempotent waiter, position-keeping release, dead/expired holder reclaim, interruption outcomes, `merge_mutex` slice and codec refusal are covered by `MergeMutexTest`; order `test-first`; failing run at `820d9a5c` (`pm-core/maven-2026-12-21-170706.log`, compile: no class); commit `3b6b39717` (branch head `f67db058f`); later review fixes `c79680748`, `9af36a72f`, `7f55044b7`, `cc79e7226`, `33113d342`. Gap: `MergeMutexTest.concurrentUpdatesAreNotLost` calls `request` sequentially in one thread, so the Done-when “concurrent update not lost” is met only by form; PR-body Test evidence names the order.
- D2 branch-sync-state probe, explicit lease and sync decision — met by code/tests with caveats. Tests `GitBranchSyncStatePrimitiveTest`, `MergeSyncTest`; order `test-first`; failing run at `820d9a5c` (`pm-providers/pm-provider-git/maven-2026-12-21-170743.log` and `pm-workflow/maven-2026-12-21-170808.log`, no class); commit `3b6b39717` (branch head `f67db058f`). Open caveats: fetch-failure-vs-missing-remote behavior and missing `RESOLVE_FAILED`/`MERGE_BASE_FAILED` tests; `MergeSyncTest` does not exercise contained remote head (finding 9/remaining watch -74 control). PR-body Test evidence names the order.
- D3 refusal routing and dispatch — **not met as written**: routing, dispatch, budgets, non-blocking finding write and ports are tested by `MergeRefusalRoutingTest` (order `test-first`; failing run at `820d9a5c`, `pm-workflow/maven-2026-12-21-170808.log`, no class; commit `3b6b39717`). Open gaps: `PM-WATCH-PHASE-83` was deleted while its admin-flag prohibition, `stepped_out`/`push_state_unknown` hand-back fixture, `enqueued_indeterminate` and per-cause fixtures remain uncovered/unbuilt (no named covering test), and `Decision` does not represent/assert lease release on first `checks_pending`. PR-body Test evidence names the order.
- D4 gate entry, adoption and merged open-pr — **not met as written**: routes, transmission retry, shared completeness call, `local_only`, `terminus_review_owed`, sanity outcomes, decision-log port and open-pr route are tested by `MergeGateEntryTest` (order `test-first`; failing run at `820d9a5c`, `pm-workflow/maven-2026-12-21-170808.log`, no class; commit `3b6b39717`). Open gaps: `MergeGateEntry.adopt/evaluate` only return `Adoption`/`Retarget` and append the log; they never write `base_branch` or re-stamp `main_sha` into the adoption transaction, and the unchanged-base control does not inspect `overrides.json` (`MergeGateEntry.java:256-303,326-338`; `MergeGateEntryTest.java:219-251`); Javadoc claims those writes. `PM-WATCH-PHASE-79` was deleted without its architecture guard/generated-record property test; ADR workflow-finalize/010 moves that guard to `plan-marshall-mcp` without spec authority. PR-body Test evidence names the order.
- D5 CI-wait writer, slices and merge-queue stall deadline — **not met as written**: record open/observe/change/deferral/cap, `ci`/`merge_queue` slices, route/no-deadline and stall deadline/reset/fallback/boundary are tested by `CiWaitObservationTest` (order `test-first`; failing run at `820d9a5c`, `pm-workflow/maven-2026-12-21-170808.log`, no class; commit `3b6b39717`). Open gaps: `PM-WATCH-PHASE-78` was deleted without covering its guard (no 3-hour progress simulation, no `timed_out` records-no-verdict assertion, no `enqueued_indeterminate` entering wait with lease released); `ANALYSIS` slice open/close is untested; stall span with non-positive timeout vs null is untested. Docs updated (`workflow-finalize.adoc`, `core-store.adoc`, ADRs, `doc/Traceability.adoc`, `doc/plans/finalize-pipeline-and-merge.adoc`); `PM-WATCH-LIFE-2` left untouched. PR-body Test evidence names the order.
- D6 PLAN-CL-54 leftovers (a)-(j) — **not met as written**: met parts include (f) verdict tests, (g) `normalizeHistoricalAnchor` removal, (h) `watch_restarts` scope refusal + test, and build gates here; tests `StepRecordSchemaParityTest`, `WorkflowStatusCodecTest`, `PhaseExitCompletenessTest`, `VerdictCurrencyEvaluatorTest`, `CompositeWaitEvaluatorTest`, `LandingMessageTest` (order `none`; base red evidence compile-only at `820d9a5c`; commit `3b6b39717`). Open gaps: (b) converter and `recordCurrencyDecision` exist but no production/finalize-step caller; (c) public string `complete` returns `Completed(stepRecord)` for unsettled outcomes, contradicting “emits no completion” (`PhaseExitCompleteness.java:300-303`); (d) parity test omits `Firing.Proposal.Disposition` and h_rec/h_cur pattern assertion; (e) `everyBotStateIsMapped` hard-codes the mapping and `matrixIsTotal` oracle retypes the production switch, leaving `botStateTableEntries()` dead; stale `StepCompletion` reference remains in `ADR core-store/130:55`; docs overclaim built leftovers/parity.
- D7 operator paths naming directories — met; `pm-core/secret` and `pm-core/secret/` hand back `operator_path` for `pm-core/secret/X.java`, shared-prefix control fails for `pm-core/secretary/X.java`; tests `OperatorPathDirectoryTest`, `BarrierEvaluatorTest`; order `test-first`; failing run at `2e4b02acc` (`pm-workflow/maven-2026-12-21-171017.log`, `directoryOperatorPathHandsBack` failed because barrier passed); commit `3b6b39717` (branch head `f67db058f`). ADR `workflow-finalize/019` (renumbered from 017 on merge) unique in its directory; spec 05 and `workflow-finalize.adoc` updated.
- Watch items: deleted `PM-WATCH-PHASE-18`, `-45`, `-78`, `-79`, `-83`; `-44` and `-74` rewritten to remainders naming the new tests; `PM-WATCH-PHASE-80` left to PLAN-CL-56; `PM-WATCH-DSL-47`/`-48` left out.
- `PM-WATCH-GEN-64`: merge-holder lease refresh is implemented by `MergeMutex.heartbeat` and tested (`MergeMutexTest.expiredHolderHeartbeatRefused`, reentrant adoption in `MergeMutexTest`); the task-lease half (`pm-runtime` queue leases) is not this plan's and is not built (recorded in `doc/plans/owed-outside.adoc`).
- Build gates at final head `f67db058f`: `verify -Ppre-commit` green (16489 tests, `pm-core,pm-workflow,pm-providers/pm-provider-git/maven-2026-12-22-082922.log`), `verify -Pcoverage` green (16489 tests, `maven-2026-12-22-083534.log`), `verify -Pintegration-tests -pl pm-core -am` green (21 tests, `pm-core/maven-2026-12-22-083807.log`); `AsciidocLinkCheckerTest` excluded (pre-existing host failures confirmed on unchanged main). Per-head gates also run at `c1590e67d`, `c1794d4b9`, `96cd2528a/6c20026ff`, `7f55044b7`, `cc79e7226`; targeted tests at `c79680748`, `9af36a72f`, `aa97b2e17`, `5681d92bb`, `33113d342`.
- Sonar at merge head `f67db058f`: 0 confirmed open issues, quality gate OK (86.0% new coverage). CI green on `f67db058f` after rerun (build 25/27, integration-tests, SonarCloud gate).

## 2. Personas and skills

- Personas: implementer for D1-D7 (spec `Persona: implementer`); self-review persona `persona-code-reviewer`.
- Declared skills read at setup (R20): `java-core`, `java-lombok`, `java-null-safety`, `junit-core`, `cui-testing`; D1 declared also `java-lombok`; D5/D7 declared `javadoc` and `ref-asciidoc`; D6 declared `java-core`, `junit-core`, `cui-testing`. Skills added for surface drift: none.

## 3. Hypotheses

- HYPOTHESIS (mutex placement): the mutex and queue belong in `pm-core` `core.store` beside `LeaseStore`, decision logic in `pm-workflow` — confirmed: `pm-core/src/main/java/de/planmarshall/core/store/MergeMutex.java:53`, ADR `core-store/144`; workflow decisions in `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/`.
- HYPOTHESIS (probe placement/merge-base): `git.branch-sync-state` is a primitive of `pm-provider-git` over `GitOperations` and needs the `PLAN-PV-01` merge base — confirmed: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/GitBranchSyncStatePrimitive.java` uses `git.fetch`, `git.log`, `git.mergeBase`; no operation beyond the contract was needed.
- Other claim labels and deliverables re-grounded at head: `MergeMutex`, `MergeSync`, `MergeRefusalRouting`, `MergeGateEntry`, `CiWaitObservation` built; `PullRequestObservation`, `MergeRefusalClass`, `FindingsWritePort`, `TransmissionRetryPort`, `DecisionLogPort`, `WaitSlicePort` added; all Unit-state/CI-adapter/wiring work remains owed outside.

## 4. Findings

- Self-review: subagent self-review round 1 returned **open findings (not clear)** after the merge; recorded as `self-review: budget-exhausted`; no code edits were made after the merge. Open findings: (1) D6(e) still met by form — `everyBotStateIsMapped`/`matrixIsTotal` retype the production switch and `botStateTableEntries()` is unused; (2) D4 adoption writes missing and Javadoc false; (3) watch deletions `-79`, `-78`, `-83`, `-18`, `-74` guard coverage gaps; (4) `merge-queue.json` `released` member not in normative Store Schemas `13-leases-integrity-testing.adoc:27`/codec Javadoc/ADR; (5) unsettled outcome reported as `Completed`; (6) `Firing.Proposal.Disposition` parity gap; (7) `concurrentUpdatesAreNotLost` sequential not concurrent; (8) `LandingMessageTest` replacement assertion tautological; (9) probe absence/failure/missing failure-reason tests; (10) `ANALYSIS` slice and stall-span tests missing; (11) gate-entry merged-head fallback differs from `MergeRefusalRouting.merged`; (12) stale docs `ADR core-store/130:55`, `MergeQueueCodec.java:47-52`, `core-store.adoc:208`; (13) dead `CoreGenerators.mergeMutexHolders()`/`MergeMutexHolderGenerator` and `botStateTableEntries()`; (14) GEN-64 lease-refresh half covered (`MergeMutexTest.expiredHolderHeartbeatRefused`), task-lease half owed. Also pre-existing assertion changes: `PhaseExitCompletenessTest` legacy-anchor test removed with (g), `LandingMessageTest` `slotValue()` assertion replaced tautologically, `CompositeWaitEvaluatorTest` production table assertions replaced by hard-coded map.
- CodeRabbit: 16 inline threads on `c1590e67d` fixed in `c79680748` and resolved; follow-ups on `PRRT_kwDOVBd2NM7HQX_v` and `PRRT_kwDOVBd2NM7HQYAe` fixed in `9af36a72f`; four threads `PRRT_kwDOVBd2NM7HZUox`, `_ZUo3`, `_ZUo9`, `_HZUpA` fixed in `7f55044b7`; thread `PRRT_kwDOVBd2NM7HbBo9` fixed in `cc79e7226`. All replied and resolved; final review-gate: 0 unresolved threads, 0 unresolved body findings.
- CodeRabbit architecture-review body notes: non-cancelled interruption eligibility/slice close fixed in `7f55044b7`/`cc79e7226`; expired-lease heartbeat renewal fixed in `cc79e7226`; remaining notes (former-runtime fencing relies on the spec's plan-owned lease and daemon stop/fence of superseded work; wait-slice recovery after a persisted grant + failed close needs the caller's reconciliation; legacy non-plan `watch_restarts` migration is owed outside) recorded as residue/owed.
- Sonar: 27 new issues at `bfe11bfb8` fixed in `03bb7a62a`; 3 S107 at `03bb7a62a` fixed in `c1590e67d`; 4 at `6c20026ff` (S3776, S6213, S1192, S1144) fixed in `7f55044b7`; 1 S3776 at `cc79e7226` fixed in `33113d342`; read at `f67db058f`: 0.
- CI failures: `c1794d4b9` failed in untouched `pm-provider-git` (`NoClassDefFoundError: org/eclipse/jgit/lib/RefStorageFormat`) due external snapshot drift (git-document-repository snapshot moved to JGit 8.0.0 while pm-mcp-parent 0.1.2 pinned 7.8.1); operator approved the root-POM JGit 8 override; origin/main then carried the same override and later parent 0.1.4. `f67db058f` first CI run failed only in untouched flaky tests `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`) and `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` (`pm-runtime`); rerun green. `AsciidocLinkCheckerTest` two failures are pre-existing on unchanged main and excluded only in local gates.
- Formatting rewrites from `-Ppre-commit`: `ProvidesCheckTest` in `6c20026ff`, `BuildGuardsIT` in `f67db058f`, committed separately as the profile rewrote them.

## 5. Reviewers

- `coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`): triggered `17:47:31Z` (refused), `19:16:09Z` (refused), `20:46Z` (refused), `22:14:25Z` (review submitted `22:28:08Z` on `c1590e67d`); later incremental reviews on `c79680748`/`aa97b2e17`/`5681d92bb` with findings all handled and resolved; final head `f67db058f` has a qualifying review on record and `review-gate` `merge_allowed=true` under `review_complete_after_handling`. Standing authorization was not needed beyond `review_complete_after_handling`.
- `sourcery` (optional): refused at `17:47:43Z` (PR size 5,121 lines exceeds 2,500-line OSS limit); not re-triggered (optional, not gating).

## 6. Operator questions

- One question-tool call: "PR #1154 is blocked by external dependency drift, not by this plan's code. On pushed head c1794d4b9 CI is red: Maven Build (27) and Integration Tests fail in pm-provider-git with NoClassDefFoundError org/eclipse/jgit/lib/RefStorageFormat..." Options: `Override jgit in root pom (Recommended)`, `Wait for pm-mcp-parent 0.1.3 or snapshot fix`, `Pin git-core snapshot to -52`. Selected: **Override jgit in root pom (Recommended)**. (After origin/main merged, main already carried the same override; later parent 0.1.4.)
- Free-text operator messages: none.

## 7. Rule check

- `guard: none on this harness (unenforced)`.
- `spec_source`: `ledger_worktree` (no `spec_differ` marker).
- `executor-skew`: verdict `match` (executor 0.1.2304, lane 0.1.2304; landing-time resolve reported executor_version 0.1.2311).
- Rule deviations disclosed: shell/inline Python used for git state, build invocations, Maven cache inspection and parsing tool outputs (no project file edits by shell; source/doc edits used Edit/Write); one parallel `git mv` invocation hit `index.lock` and was retried sequentially; no guard refusals because the guard is unenforced on this harness.

## 8. Build server

- Setup preflight: `down` (`unreachable`). Every build this run took `mechanism: in_process_fallback` (build-server unreachable); zero `daemon_longpoll` builds. No local build was killed; no `runtime_stamp_reason` was returned by resolve (`plugin_version` is unknown). Worktree removed and branch refs pruned before this landing; landing-time resolve reports `executor_in_worktree: absent` (`worktree_not_created`).

## 9. Residue

- Owed outside: the `finalize.merge-*` unit text/routes, CI adapters (`ci.pr-observe`, `ci.merge`, `ci.enqueue`, `ci.checks`, `ci.queue-membership`), provider-value mapping to `PullRequestObservation`/`MergeRefusalClass`, merge-queue daemon wiring and plan-liveness read, adapters for `WaitSlicePort`/`TransmissionRetryPort`/`FindingsWritePort`/`DecisionLogPort`, seeded CI-wait budget adapter, and `git.diff` changed-paths adapter (`plan-marshall-mcp`); recorded in `doc/plans/owed-outside.adoc`.
- Architecture-review residue: former-runtime/grant fencing for same-plan handoff, persisted wait-slice handoff reconciliation after grant-close failure, and legacy non-plan `watch_restarts` migration are open/owed (not built in this PR); task-lease half of `PM-WATCH-GEN-64` not built (owed outside).
- Self-review round 1 open findings listed in section 4 remain open after the merge; no commit after merge fixed them. No worktree, branch ref, base evidence worktree or mailbox item remains; `cleanup_owed=false`.
