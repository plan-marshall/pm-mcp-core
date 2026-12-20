# Landing Analysis: PLAN-CL-24 — The needs-operator overview, running work, scope events and ended work

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
pr: #1118 (merged by the merge queue as 03cb0ef0d84476713a816fe958b593996d43727e, 2026-12-20)

> Landing record for PLAN-CL-24, a runbook-lane run (sender `rb-cl-24-needs-operator-overview-and-ended-work`, messages `-001` and `-002`). The lane's message is a lead. `-001` was written with the PR open; `-002` is the final one and supersedes it.

## Corroborated against ground truth

- PR #1118 merged; the merge is 43 files (3279 insertions, 158 deletions). `landing-check` (`-002`): `complete: false`, `missing_keys` = `total_tokens`, `plugin_version`. Open Defect of the lane.
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps` all `done`, `self-review:clear`. `deliverables_done=8` of 8. Review numbers (0 unresolved threads, 11 CodeRabbit threads fixed, Sonar 0 open, gate OK, 87.7 % coverage) are the lane's own, **not re-verified**.
- CI history from the lane: the Java 25 build first failed at the Sonar scanner ("Could not find the pullrequest"), then 25, 1 and 2 Sonar issues fixed; `BuildLogBoundsTest` flaked; `WorkerParametersTest.claude` failed on the updated pm-api snapshot (ack deadline 15 s) and was fixed in `987412c4b`, a file outside the declared surface.

## Surface delta (declared 36, realized 43)

`expansion_detected`: 13 added, 6 declared paths not in the merge. **None of the omissions matters:** `NeedsOperatorSource.java` and `EpicHeader.java` (read, not changed), `HoldActs.java`, the two generator classes (no new generator), and the ADR placeholder (realized as ADRs `workflow-plan/038` to `040`).

Added (13): 6 ADRs (`core-service/002`, `workflow-plan/038` to `040`, `runtime-web/002`, `runtime-start/034`) and two developer guides (true scope), `InFlightLandingStatePort` (declared by the spec's prose, not its surface), `OverdueActs` and two test resources (D5), and `WorkerParametersTest` (forced by the pm-api snapshot). The 13 count in the check is the declared-versus-realized difference, so the ADR placeholder's replacement is counted once.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 needs-operator composer | shipped, **partial** | `NeedsOperator`, `PlanNeedsOperator`, `HoldNeedsOperator`; the closed order of the 14 kinds is right. The scope parameter is decorative (`NeedsOperator.java:177-180` returns `summarize(sources)`), "a paused plan adds no item" has no test, "unavailable" is one flag for the whole summary |
| D2 running work | shipped, **partial** | `RunningWork` sorts caller-supplied `ProjectFacts`; `InFlightLandingStatePort` has no reader and no implementer; a project with only a needs-operator entry stays listed (`RunningWork.java:211`) against "a project with nothing running is absent" |
| D3 scope events | shipped, **partial** | envelope, catalogue check, 1000 buffer and resume/reset are in; `stream.closed` is never emitted, the close reason is unvalidated, the class is not thread-safe |
| D4 ended work | shipped, **partial** | tombstone filter and epic rule are in; the cursor is an offset, not a key |
| D5 overdue | shipped, **partial** | (a)(b)(c)(d)(f) done; (e) pins `store_unreadable` where the Done-when asked for another cause; `retireVanished` has no caller |
| D6 timeline cursor | shipped, **partial** | stable for the late wait row; the job-ends and attempt-closes cases are not asserted; the tie ordinal is a hash |
| D7 traceability | shipped | the wait-row section matches the code; the block names no PM-* requirement id (minor) |
| D8 cleanup retirement | shipped | `CleanupCheck.reopenedItems` retires a reopened postponed job through the overlap of item refs; the tested path is right |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `03cb0ef0d`: no build, no test run, no write.
- **Verdict:** layer 1 inconsistent; layer 2 partial; layer 3 defects, **no blocker**. The orchestrator **re-read** `PlanTimeline.java:218-222`, `EndedWork.java:145-180`, `RunningWork.java:205-215`, the `git grep` of `InFlightLandingStatePort` in `src/main` (the interface and one import) and `NeedsOperator.java:126-185`. The remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1 (minor)** ADR `workflow-plan/038` says "an epic without a terminal reason is running" and "only the enrolled projects are read (`EnrolmentStore.projectIds()`)": neither exists in code (`EpicFacts` has no terminal reason, `RunningWork` reads no store). It also repeats the spec's "ordered by the start of their oldest active work" without the direction; the code sorts newest first (`RunningWork.java:226`).
- **L1-2 (minor)** The spec of D5 offers two readings (`(b)` "or the span is derived without the stamp", `(e)` "its own refusal cause or a stated contract") beside a Done-when that requires one; the plan is not self-consistent. `runtime-start.adoc:350` and the `OverdueWaitDetector` Javadoc still name `ProgressAwakeClock`, which the commit removed.
- **L1-3 (minor)** ADR `workflow-plan/040` and the guide call the tie ordinal "deterministic"; it is a hash (L3-1). ADR `runtime-start/034` joins two unrelated decisions. The Traceability blocks name no requirement id.
- ADR numbering: no new collision (`runtime-start` already held two `030-*` files).

### Layer 2 — Implemented

- **L2-1 (major, D2)** `InFlightLandingStatePort.inFlight()` has no caller and no implementer; `RunningWork` takes `List<InFlightLanding>` inside `ProjectFacts` and the test hand-builds it. The Done-when says "listed through the port, tested with EasyMock". **Placed:** PLAN-CL-98 deliverable 7.
- **L2-2 (major, D2)** A project with nothing running stays listed when it carries a needs-operator entry (`RunningWork.java:211`); `RunningWorkTest.workspaceOnlyNeedsOperatorKeepsProject` pins the deviation and ADR 038 records it as intended. **Placed:** PLAN-CL-98 deliverable 7.
- **L2-3 (major, D1)** `summarize(ScopeType, …)` ignores the scope; `NeedsOperatorTest.closedOrderAtEachScope` loops four scopes over one source and cannot fail on per-scope behaviour. **Placed:** PLAN-CL-98 deliverable 8.
- **L2-4 (major, D5(e))** The Done-when clause "a cause that is not `store_unreadable`" is not realised; the lane chose the "stated contract" branch. **Placed:** PLAN-CL-98 deliverable 8(d), with the operator question recorded.
- **L2-5 (minor)** D1: no "pause" token in any test; `available` is one flag. D3: `STREAM_CLOSED` is a constant never used, `publish` after close throws `IllegalArgumentException`. The lane's "all 8 met" is overstated for D1 to D6.

### Layer 3 — Correct

- **L3-1 (major) The timeline sequence is a hash tie.** Re-read. `seqOf` is `micros * 1000 + source * 100 + floorMod(tie.hashCode(), 100)` (`PlanTimeline.java:218-222`); two entries with one anchor microsecond and source collide with about 1 % probability, and `page()` filters `seq > cursor`, so a boundary between equal sequences skips the second; entries sharing an instant are ordered by hash, not log order. **Placed:** PLAN-CL-98 deliverable 6.
- **L3-2 (major) The test cannot prove the cursor for two of the three late changes.** `PlanTimelineTest.assertHeldSeqsKept` skips keys beginning `job|` and `queue_attempt|`; moving the job anchor to `endedAt` would not fail. Only the late wait row is proved. **Placed:** PLAN-CL-98 deliverable 6(c).
- **L3-3 (major) The ended-work cursor is not stable.** Re-read. The cursor is the number of items already delivered over a newest-first list (`EndedWork.java:165-177`): an item that ends between pages repeats entries, a tombstone skips one; `EndedWorkTest.pagesInOrderWithStableCursor` pages an unchanged list. It contradicts the identity-keyed cursor D6 builds in the same PR. **Placed:** PLAN-CL-98 deliverable 6(d).
- **L3-4 (major) `ScopeEventStream` is not thread-safe** (`ArrayDeque`, `lastSeq`, `closedReason` unsynchronised; `resume()` mutates through `resetEvent()`), and no document states it. **Placed:** PLAN-CL-98 deliverable 8(c).
- **L3-5 (disclosed, major) No new type has a production caller:** `NeedsOperator`, `PlanNeedsOperator`, `HoldNeedsOperator`, `RunningWork`, `ProjectDetail`, `EndedWork`, `ScopeEventStream`, `InFlightLandingStatePort` and `OverdueWaitDetector.retireVanished` are reached from tests only. `owed-outside.adoc` names the routes, transport, event catalogue, machine-wide list, the injected event set, the `credential` and `bundle_drift` producers and the cleanup wiring, but **not** the assembly reading the stores into `ProjectFacts`, the port's implementer, the `endedEpics` header lookup, the `needs_operator.changed` publication or the `retireVanished` sweep. **Placed:** PLAN-CL-98 deliverable 7(e) adds the rows.
- **L3-6 (minor)** `OverdueWaitDetector.reached()` is false for a zero expected duration; `retireVanished` is unsynchronised and leaves the anchors; `PlanNeedsOperator` repeats the workspace `setup` count per plan and covers `operator_wait` for class ASK only; `ScopeEventStream`'s reset event carries `Instant.EPOCH`; `EndedWork` skips an archived plan without an outcome silently; a null activity is defaulted to running; `CleanupCheck`'s retirement is recomputed on every read and is not journaled (it covers "ignore", not "delete"). Covered by deliverables 6 to 8 where they touch the same code; otherwise they stay here.

### Conformance

Deviates: R10 for the tests named in L2-3, L3-2 and L3-3 (they cannot fail on the behaviour they name); the lane's report of "met" for D1 to D6. Conforms: ADR numbers unique, `@Builder` on the four-component records (after `137e90d45`), assertion messages, EasyMock, no dependency change, Sonar gate green on the merge head by the lane's read.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

L2-1 to L2-4 and L3-1 to L3-5 become **PLAN-CL-98 deliverables 6, 7 and 8**: no staged plan sits on `pm-workflow/plan`, `core/service` and `runtime/web` with room (`PLAN-CL-76` has 7 and reads `EndedWork`; `PLAN-CL-82` has 7 and is not on this code), so the third shared leftover plan takes them with the `PLAN-CL-95` remainder (operator rule of 2026-12-13). The minors stay here.

## Reconciliation actions

Row stamped (`pr 1118`, this landing, `rb-cl-24-needs-operator-overview-and-ended-work`), `shipped`, archived; inbox messages `-001` and `-002` archived; `epic.md` Open Defect entry written; the `process-and-overview` package stays `open` (the lane's README says so). Dependants of CL-24: none staged.
