# Landing Analysis: PLAN-CL-55 — Finalize merge path

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1154 (merged by the merge queue as 3b6b39717a463e49d52aa4db79b8a5e2960c1414, 2026-12-22)

> Landing record for PLAN-CL-55, a runbook-lane run (sender `rb-cl-55-finalize-merge-path`, message `-001`, revision 1, amended). The lane's message is a lead; every major below was re-read by the orchestrator at the merge commit.

## Corroborated against ground truth

- PR #1154 merged: 66 files, one parent (`18393bbde`), so `git diff 3b6b39717^1 3b6b39717` is the plan's footprint. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (recorded as unknown, not a defect). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:budget-exhausted` (the round returned open findings after the merge and no commit followed); `deliverables_done=2` of 7 by the lane's own count; `unresolved_review_threads=0`; Sonar 0 open, gate OK (as the lane states it).
- The leaf read git only. The lane's build and coverage results, CI, Sonar, the CodeRabbit threads and the failing-run ids were not verified.
- The new classes (`MergeMutex`, `MergeSync`, `MergeRefusalRouting`, `MergeGateEntry`, `CiWaitObservation`, the ports) have no production caller in this repository; the wiring is owed to `plan-marshall-mcp` and is a row of `doc/plans/owed-outside.adoc`. So nothing on `main` can be broken by them.

## Surface delta (declared 50, realized 66)

Declared and realized: 39. Declared and not realized: 11, of them six renamed or relocated (`StepCompletion` became `PhaseExitCompleteness`; the two `NNN-` ADR names became `144`, `018`; `WaitSlicePort` moved to `pm-core core/spi`) and five untouched (`doc/log-messages/*`, `job-runtime/01`, `state-catalogue/05` and `07`, `StepRecordTest`). Added: 27, all warranted or benign: six ADRs (R06), the parity and codec tests of the leftovers, the two pre-commit rewrites (`BuildGuardsIT`, `ProvidesCheckTest`, committed separately as the gate required), the `generated-builder-refusal-exceptions.txt` baselines and the `package-info.java` updates. No file outside the repository's own source, tests and docs.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 merge mutex and FIFO queue | **partial** | FIFO, idempotent waiter, position-keeping release, dead and expired reclaim, interruption fates and heartbeat are built and sound by reading; the concurrency clause is proved by a sequential test (M4); the `released` member is undocumented (M4) |
| D2 branch-sync-state probe, lease, sync decision | met, caveats | `GitBranchSyncStatePrimitiveTest` asserts `resolve_failed` for the remote ref; the local-ref failure, `MERGE_BASE_FAILED` and the `CONFLICT` to `diverged` mapping are untested; `MergeSyncTest` never has a remote head the local head contains (minors) |
| D3 refusal routing and dispatch | **partial** | routing, dispatch, budgets and the non-blocking finding write are tested; `Decision` cannot say "lease released" (M3); `PM-WATCH-PHASE-83` was deleted with its fixtures unbuilt (M2) |
| D4 gate entry, adoption, merged open-pr | **not met as written** | `adopt` and `evaluate` write neither `base_branch` nor `overrides.json` nor `main_sha`, and the control asserts the returned record (M1); `PM-WATCH-PHASE-79` deleted without its guard (M2) |
| D5 CI-wait writer, slices, stall deadline | **partial** | stall deadline, reset, fallback and boundary match Timeouts § `merge-queue-wait`; the 3-hour progress case, `timed_out` recording no verdict and `enqueued_indeterminate` entering the wait are untested; `ANALYSIS` slice open and close untested; the type returns records and writes no store (M2, minors) |
| D6 PLAN-CL-54 leftovers (a)-(j) | **partial, met by form** | (f), (g), (h) and the gates met; (b) has only a test caller; (d) and (e) met by form (M5) |
| D7 operator paths naming directories | met | `BarrierEvaluator.matchesGitPathspecGlob`: `pm-core/secret` and `pm-core/secret/` hand back for `pm-core/secret/X.java`, the shared-prefix control `secretary` passes; ADR `workflow-finalize/019` unique |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `3b6b39717`; all five majors were re-read by the orchestrator at the merge commit and held.
- **Verdict:** **0 blockers, 5 majors, 14 minors.**

### Majors

- **M1 (layers 2 and 3, re-read) D4 adoption writes are not built and the docs say they are.** `MergeGateEntry.adopt` (`:326-338`) and `evaluate` (`:272-278`) call `decisionLog.appendBaseRetarget(...)` and return a record; nothing writes `base_branch`, `overrides.json` or re-stamps `main_sha`, and `adopt` returns `mainSha = observedBaseHead` when the base is unchanged. Spec D4(b) says it writes them in the adoption's transaction. `MergeGateEntryTest` (`:219-251`) is named "leaves the overrides as the start wrote them" and asserts the returned record only. `doc/plans/finalize-pipeline-and-merge.adoc` ("Status after PLAN-CL-55") and `doc/Traceability.adoc` say adoption is built; `owed-outside.adoc` names the adapters but not the write transaction. The lane disclosed it (its finding 2). **Placed as PLAN-CL-101 D3.**
- **M2 (layer 3, re-read) five watch items were deleted although the guard each names is not covered.** `doc/implementation-watch/phase-workflows.adoc` lost `PM-WATCH-PHASE-18`, `-45`, `-78`, `-79` and `-83`; the Done-when allows a deletion only where a named test covers the guard. `git grep PHASE-79 pm-workflow/src/test`, `enqueued_indeterminate` and `push_state_unknown` find nothing in the tests at `3b6b39717`; `CiWaitObservation.MergeQueueWait` (`:112`) has no verdict member; `-18`'s first clause (the `sync-baseline` no-op) has neither test nor code; ADR `workflow-finalize/010` hands the architecture guard to `plan-marshall-mcp` with no owed row and no spec authority (`pm-workflow` carries no ArchUnit, and adding it needs the operator). Only `-45` is covered (`MergeMutexTest.twoPlansAdmittedInFifoOrder`). The lane disclosed four of the five; the document's own claim "each deleted where a named test covers its guard" is false. **Placed as PLAN-CL-101 D4.**
- **M3 (layer 2, re-read) D3 cannot express "lease released".** `MergeRefusalRouting.Decision` (`:178`) has no release member and `checksPending` (`:262-264`) returns `EVIDENCE_WAIT` without one, while spec D3 says the first `checks_pending` and a `not_mergeable` refusal release the lease. No test and no owed row. Disclosed by the lane. **Placed as PLAN-CL-101 D3** (one fix with M1: both are the decision records of the merge gate).
- **M4 (layers 2 and 3, re-read) the concurrency claim is a sequential test and the `released` member is unnamed in the normative documents.** `MergeMutexTest.concurrentUpdatesAreNotLost` (`:319-340`) calls `request` three times on one thread under a display name that says "concurrent transactions", and ADR `core-store/144` Consequences claims "concurrent enqueue survival"; `MergeMutex` does take the repository transaction and lock (`:312-314`, `:466-468`), so interleaving is prevented by construction, but nothing proves it. `released` is in `merge-queue.schema.json:40` and `MergeQueueCodec.java:129,265` and absent from `13-leases-integrity-testing.adoc:27`, the codec Javadoc (`:47-49`) and ADR 144. The lane disclosed both (findings 4, 7, 12). **Placed as PLAN-CL-101 D5.**
- **M5 (layer 3, re-read) D6 stays met by form.** `CompositeWaitEvaluatorTest.matrixIsTotal` (`:422-447`) still reads the retyped production switch (`:453-493`), `everyBotStateIsMapped` holds a hard-coded copy, and `CompositeWaitEvaluator.botStateTableEntries()` (`:621`) has no caller; `StepRecordSchemaParityTest` never touches `Firing.Proposal.Disposition` (`Firing.java:190`) or the `h_rec`, `h_cur` patterns; the finalize step's `skipBasis` write has no owed row; the `doc/plans` status line says the leftovers and test cleanups are built. Disclosed by the lane (findings 1, 6, 13). **Placed as PLAN-CL-101 D5.**

Placement: PLAN-CL-101 had two deliverables (the sixth shared leftover plan); D3, D4 and D5 are appended and it stands at the cap of 5. No staged plan sits on the merge-gate, merge-mutex or watch-guard location (CL-49 and CL-50 share only the `workflow/finalize` directory, for the change map and own calls).

### Refuted or overstated lane claims

- D6(c) "`complete` contradicts 'emits no completion'": `PhaseExitCompleteness.java:301-303` returns the record unchanged wrapped in `Completed`, and the Javadoc (`:283-294`) says "unchanged"; the behaviour is right and only the result type misleads. Not a spec violation (a minor).
- D2 "missing `RESOLVE_FAILED` tests": the remote-ref case is asserted (`failedRemoteLookup`, `:190-206`); the local-ref case, `MERGE_BASE_FAILED` and the `CONFLICT` mapping are what is untested.
- The lane's self-review rule scan and the leaf's own found none of: catch of `Exception` or `RuntimeException`, `System.out`, Mockito, a hand-written `WaitSlicePort` double, `Random`, a new logging call.

### Minors (kept in the record)

- m1 `CoreGenerators.mergeMutexHolders()` and `MergeMutexHolderGenerator` have no consumer.
- m2 `LandingMessageTest.java:97` `assertFalse(result instanceof Written)` is tautological after `assertInstanceOf(Refused.class, ...)` on a sealed type.
- m3 `ADR core-store/130:55` still says `StepCompletion`; `core-store.adoc` still says "(PLAN-CL-55 deliverable 5)".
- m4 `MergeSyncTest`, `MergeRefusalRoutingTest` and `CiWaitObservationTest` use no `Generators.*` (fixed `"a".repeat(40)`, `"main"`, `T0`) where the repository rule demands generated data and these are not wire contracts.
- m5 `MergeSyncTest` never has a remote head the local head contains; `MergeSync.decideSync` cannot represent "changed paths unknown" (an unresolvable footprint with empty `baseChangedPaths` gives `not_required`, `touchesFootprint:307`).
- m6 `MergeMutex.Hub` (`:678`) is a private-constructor holder where CLAUDE.md wants `@UtilityClass`.
- m7 `MergeMutex` calls `WaitSlicePort` inside the open `merge.lock` transaction (`:344`, `:356-358`, `:387-388`): a slow adapter holds the short lock and there is a lock-order risk against the scope lock (read from source only).
- m8 a live holder whose lease expired and then re-requests loses its FIFO position (`:320-325`), against "the enqueue is idempotent".
- m9 `MergeGateEntry.evaluate` and `adopt` each log the retarget, and with nothing persisting the new base every gate re-entry logs it again (part of M1's fix).
- m10 `MergeGateEntry.java:265-266` falls back to `observation.headSha()` for the merged head while `MergeRefusalRouting.java:288` does not (lane finding 11); the gate order is `local_only`, `terminus_review_owed`, completeness, where the spec item 1 lists `incomplete` first.
- m11 `BarrierEvaluator.matchesLiteralPathspec` matches a slash-less literal at any depth, which git does not, although ADR 019 is titled "as git does"; a glob of only `/` matches every path.
- m12 the `ANALYSIS` slice open and close and a non-positive stall timeout are untested; `CiWaitObservation` returns records and writes no store while the docs say "writer".
- m13 `MergeSync.SyncKind.PUSH` has the wire name `pushed`.
- m14 not verifiable from git: whether the external `fetch` of an explicit refspec for a missing remote branch returns OK, so the `remote_absent_*` states may be reachable only through a stale tracking ref (`GitBranchSyncStatePrimitive.java:112-114` maps every non-OK fetch to `fetch_failed`).

## Residue the lane named

Owed outside (`plan-marshall-mcp`): the `finalize.merge-*` unit text and routes, the CI adapters, the provider-value mapping, the merge-queue daemon wiring and plan-liveness read, the adapters for the four ports, the CI-wait budget adapter and the `git.diff` changed-paths adapter. Open and not built: the former-runtime and grant fencing, the wait-slice handoff reconciliation after a failed grant close, the legacy non-plan `watch_restarts` migration, and the task-lease half of `PM-WATCH-GEN-64`.

The JGit 8 root-POM override came from `main`, not this diff (`pom.xml` is not in the 66 files). The operator's answer in the lane (override jgit in the root pom) is already carried as a watch.
