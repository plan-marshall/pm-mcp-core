# PLAN-CL-19 landing — the hold `overdue` of a stall-watched wait, its record and its acts

epic: pm-mcp-core-closure
workstream: WS-04
pr: #1039

PR #1039, merge commit `bde9e5ff9` (squash through the merge queue, 2026-12-18T04:37:45Z). Lane plan id: `rb-cl-19-overdue-hold`. Six deliverables, all reported met. Self-review `clear`. Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed` true, reason `all_handled`: matches the landing. Sonar: the landing says 0 open at head `679a0732b` (the first run had 33 findings, all fixed); the read is `undecidable` (merged PR), `analysis_revision` `679a0732b`, the lane's revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence. Surface: 53 realized paths, 32 declared, 31 undeclared (mostly the six ADR link rewrites, the specs and guides), 10 declared and untouched.

Analysis: one read-only level-3 leaf over the merge (no build, 71 reads; it did not open the failing-run logs under `.plan/local`, so every "failing run at …" claim is unverified), then the orchestrator re-read the untouched-hold test, the detector constructors, the awake-span branch and the act catch at the merge commit.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| Re-read first at the head of `main` | shipped-as-specified | CL-08, CL-17 and CL-18 are ancestors of the base `9199b4ea7` |
| D1 record `plan_overdue` and the two keys | shipped-as-specified, two weak tests | `AuditEvent.planOverdue` (`:571`), `PLAN_OVERDUE`, the detail constants, the two factor keys appended to `stalled-scope.properties` (the tag block untouched); `AuditEventTest` can fail on each detail; `missingFactorKeyFailsLoad` and `nonNumericFactorValueFailsLoad` test `LimitProperties.value`, which existed, not the detector's load (`OverdueWaitDetectorTest.java:128-152`); the base evidence for D1 and D5 is one compile-red log |
| D2 detection cases (a) to (i) | shipped-as-specified, case (h) weak | cases (a), (b), (c), (e), (f), (g), (i) pinned by tests that can fail; (d) only on the fixture path; (h) `derivedOnReadNoMember` compares a builder with itself (`:499-507`), only the component-name check can fail; stall tests untouched |
| D3 scenarios against the real record, clock and `awaited` | **shipped-partial** | the real-record scenarios exist, but the progress-stamp seam of `awakeSpan` (`OverdueWaitDetector.java:406`) is never exercised: the scenarios use an unstamped `ProgressAwakeStamps` (`OverdueWaitDetectorTest.java:599`); the deferral is subtracted and added back and cancels in the real-record path, so setting it to zero passes every real-record test |
| D4 acts over ports, Task 6, package close | **shipped-partial** | each act, the confirmation refusal, `released` for a cleared hold, the port refusal and `refreshFailureAfterPerformKeepsSuccessAudit` are real tests; the "route unchanged" control cannot fail (below); the Task 6 test covers the workflow-side acts and not `HoldActs` or `OverdueActs`; the package file is deleted as the spec's C-9 requires, and the held, `landing_failed` and `condition` acts stay refused as `seam_owed` |
| D5 integrity hold acts always answer | shipped-as-specified, one overclaim, one unpinned catch | stale store, stale enrolment, store refusal and unreadable store are covered; `unreadableStatusAnswersCancel` shows a `store_unreadable` refusal from `integrityHold()` (`HoldActs.java:346-348`), not a performed cancel; `acceptEditDeletedStoreRefuses` uses a cause with a digest and a size while a hold for a deleted store has none, so the null-digest path through `rebaseline` and the catch at `HoldActs.java:647-648` is unpinned (removing the catch leaves every test green) |
| D6 CI-wait refusals and near-maximum instant | shipped-as-specified | `CiWaitRecord.capFrom` (`:107`) is the only `plus()` site of the cap and covers the constructor and `observe()`; both refusals have tests that fail when the check is deleted; the read-through tests assert only `Outcome.UNREADABLE`; the sub-second check is unreachable through `read()` (wire seconds are integers) |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 53 files, six deliverables.
- **Verdict:** layer 1 holds; layer 2 findings (2 majors that are tests, minors); layer 3 findings (minors); 0 blockers.

### Layer 1 — Specified

Premises hold: `HoldKind.OVERDUE` and `NeedsOperatorSource.Kind.OVERDUE` exist with their port; the timeouts specification holds the overdue factor 3 and the long-wait factor 10; the stall threshold compares `idleSeconds < THRESHOLD`, so a value at the threshold is stalled, and `reached(...) >= 0` in `OverdueWaitDetector.java:368` follows the same rule. The tag block of `stalled-scope.properties` only gained 5 lines (3 comment lines, 2 keys) where the spec said "only the two new keys" (a trivial deviation).

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| `untouchedHoldCallsNoPort` verifies `observation` and `cancel`, ports the detector is never given: `OverdueWaitDetector`'s constructors take an `AuditSink` and an `OperatorPort` (`OverdueWaitDetector.java:99-123`, re-read), the test builds the detector from two nice mocks it never verifies, and `verify(observation, cancel)` (`OverdueActsTest.java:305`, re-read) checks mocks no code under test touches; the "control" is a zero-span wait. The Done-when "the untouched hold keeps its route" and the Traceability row "verified" rest on it | checked, **refutes (a test that cannot fail; the claim is met by form)** — **placed** (CL-24 D5(a)) |
| the progress-stamp path of `awakeSpan` (`OverdueWaitDetector.java:406`, re-read: when `from` equals the stored `updated_at` the span becomes the engine's awake stamp, a different clock from "since the change or the wait began"); if the writer does not bump `updated_at` on a no-change observation, any recorded progress inside the wait would shorten both spans and silence the overdue hold; no test stamps | not_shown_by_reading, **a gap in the D3 clause "spans from `ProgressAwakeStamps`"** — **placed** (CL-24 D5(b)) |
| `acceptEditDeletedStoreRefuses` with a digest-bearing cause; the null-digest path (`ScopeIntegrity.rebaseline` throws, the catch at `HoldActs.java:647-648` answers `rebaseline_stale`) unpinned | checked — **placed** (CL-24 D5(c)) |
| `derivedOnReadNoMember`, `missingFactorKeyFailsLoad`, `nonNumericFactorValueFailsLoad` and the deferral (`repeatedRetryAfterReachesOverdue` passes with the deferred span set to zero) cannot discriminate | checked, tests that cannot fail — **placed** (CL-24 D5(d)) |
| landing claim "unreadable status answers cancel": the cancel is refused, not performed | checked, an overclaim — **placed** (CL-24 D5(f)) |
| `core-store.adoc:2985` and `:3472` still say a detail is "a string, an integer or a list of strings" after the nested-object widening | checked, a stale statement — **placed** (CL-24 D5(f)) |
| Task 6 covers `PlanActivityActs`, `PlanEndActs`, `PlanSettingsChange` and the fixture units, not `HoldActs` or `OverdueActs` (the landing admits the second half of the clause) | checked, minor — kept here |
| plain-text references to the deleted `doc/plans/plan-and-epic-control.adoc` remain in ADR `workflow-plan/032:70`, `workflow-plan/033:54` and `workflow-task/008:56` (not links, so link checks pass) | checked, minor — kept here |
| the failing-at-base run ids: D1 and D5 cite one compile-red log (a compile failure is not an assertion failure); D3 is described as passing scenarios | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| a provider port's `UncheckedIOException` is answered as a store refusal | `HoldActs.java:346` (re-read: the catch `StoreRefusal \| UncheckedIOException` wraps `dispatch()`, which for an overdue hold calls the provider ports) | a provider failure is answered `store_unreadable` and audited failed; the port contract has no "provider failed" cause; any other `RuntimeException` from a port escapes `act()` | minor — **placed** (CL-24 D5(e)) |
| an overdue episode of a scope that left the sweep is never released | `OverdueWaitDetector.java:375` (episodes live in the in-memory map `overdue`) | the hold stays in `currentHolds()` and in the needs-operator count until restart; whether the sweep prunes ended scopes is not shown by reading | minor — **placed** (CL-24 D5(e)) |
| a zero expected duration is overdue on the first read | `OverdueWaitDetector.java:368` | `elapsed/3 >= 0` is always true; the record admits zero (the constructor refuses only negative); upstream `SeededWaitBudget.java:78` rejects values below one second, so it needs a hand-edited store; no test with zero | minor — **placed** (CL-24 D5(e)) |
| a failed refresh after a performed integrity act loses the release report | `HoldActs.java:366-372` | the answer is `StillHeld(presented)` and `reportReleased` is skipped, so `plan.hold_released` is lost with no pending entry and no log; harmless for the overdue acts (they do not clear the hold) | minor — kept here |
| a possible duplicate `plan.hold_released` for an overdue hold | `HoldActs.java:511-514` against `OverdueWaitDetector.java:484-491` | only a stalled hold goes through `HoldReleaseDedupe`; needs a sweep between the act and the answer | not shown by reading — kept here |
| the stale check of an enrolment accept-edit is not atomic | `HoldActs.java:616-621`, `:691` | the check runs under the JVM monitor and `enrolments.rebaseline()` takes no digest; a second edit in the window is accepted unseen; the path `base.resolve("enrolments")` is a literal while `EnrolmentStore.DIRECTORY_NAME` exists; no raiser of an `enrolment_tampered` cause exists in `main/` | not shown by reading — kept here |
| the hold-still-standing check is not atomic with the port call | `HoldActs.java:341-345`, `:401` | two confirmed `cancel_run` acts both pass and both call the port; closing it is left to the owed adapters (the hold id travels in `Request`) | not shown by reading — kept here |
| an instant older than about 292 years throws out of `detect` | `OverdueWaitDetector.java:419` | `Duration.between(...).toNanos()` raises `ArithmeticException` for a hand-edited `since` or `last_change`; after a daemon restart earlier sleep counts as awake time; neither is tested | not shown by reading — kept here |
| the wait reason is hard-coded `ci` | `OverdueWaitDetector.java:85`, `:556` | right for CI and analysis waits, wrong if PLAN-CL-55's merge-queue wait is keyed in the same member | minor — kept here |
| the entry address is a literal route string naming the first hold only | `OverdueNeedsOperator.java:65` | `'/api/v1/{plans\|epics}/{id}/holds/{holdId}'`; the routes are owed to the assembly, so the contract is invented here | minor — kept here |

Checked, no defect: overflow of the expected duration is safe (`reached` divides, `multipliedBy` runs only after it is true); a different wait starts a new episode (`:350-352`, tested at `:447`); `NeedsOperatorSource` is tested for none, one and two holds; no generic catch in the changed production code; no pom or `*.schema.json` is touched.

### Surface delta: undeclared production files

| File | Change | Reported |
|------|--------|----------|
| `AuditCodec.java`, `AuditRecord.java`, `OwedAuditEvents.java` | **real**: audit and owed-record details now admit one nested object (`AuditCodec.java:260-285`, reader accepts `START_OBJECT` at `:353`, an empty nested object is still refused); records without nested details serialise byte for byte as before and `audit-record.schema.json` is unchanged (`details` is an open object), so R13 holds; an older binary reading a new log or intent file finds the record unreadable (by rule pre-1.0) | the landing's Surface note and ADR 032, generically |
| `RuntimeLogMessages.java` | **real**: a new WARN `HOLD_RELEASE_REPORT_FAILED`, id 167 (the next free id), documented in `doc/log-messages/pm-runtime.adoc:117`; the `reportOtherReleased` site is not separately asserted (the landing admits it) | yes |
| `AuditEvent.java` | **real, small**: the null-check messages of `planStalled` and `holdActed` change from `"scopeType"` to `"scope_type"` (a literal fix) | no |
| `AuditIntentFile.java`, `ScopeTransaction.java`, `EnrolmentStore.java` | Javadoc only, lock and write behaviour unchanged | neutral |
| `AlternateLimitsLoader.java`, `alternate-limits.properties` | test infrastructure shared with the stall tests (`OverdueWaitDetector` added to the isolated set, two keys); the stall tests themselves are untouched | neutral |

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components | conforms | `Wait`, `AwakeAnchor`, `WaitObservation.Request`, `RunCancelPort.Request` |
| absence as `Optional`, never a `@Nullable` return | **minor deviation** | `OverdueWaitDetector.Activity.hold()` returns null (`:236`), as the existing `StalledScopeDetector.Activity` does; the rule says existing code is no precedent; a test asserts `assertNull(hold())` |
| `LogRecord` in the holder, next free id, documented, asserted by constant | conforms | id 167 after 166; the `reportOtherReleased` site is not asserted |
| test doubles only EasyMock | conforms | no new hand-written fake |
| test data from generators, a literal only where it is the contract | partial | fixed spans (60, 120, 180, 100 to 4_000 seconds, `Duration.ofSeconds(Long.MAX_VALUE)`) in `OverdueWaitDetectorTest.java:229-234`, `:681-846` and the facts map in `OverdueActsTest.java:96` carry no contract comment |
| assertion messages of 20 to 60 characters | not shown by reading | the scan test guards the rest |
| no pom change; shipped schemas byte-stable (R13) | conforms | no pom, no `*.schema.json` |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

Every row marked "kept here" above, and the Task 6 narrowness, the plain-text references to the deleted package file, the three-comment-line deviation of `stalled-scope.properties`, and the read-through tests that assert only `Outcome.UNREADABLE`.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review `clear`; Sonar 33 open findings at the first head, all fixed (not re-verified); CodeRabbit threads handled, one on the refused `seam_owed` acts answered "reasoned, no change". The lane's failing-run claims were not verified (the leaf cannot open `.plan/local` build logs).

## Routing and Merge Behavior

`review-gate`: 0 threads, 0 body findings, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: bde9e5ff93814579fb0755064bdb62b919617c66`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1039`; `landing` `landings/PLAN-CL-19.md`; `plan_marshall_plan_id` `rb-cl-19-overdue-hold`
- [x] the majors and tests that cannot fail placed in the staged plan PLAN-CL-24 as deliverable 5 (the nearest staged plan: it builds `HoldNeedsOperator` over the same hold kinds and shares `NeedsOperatorSource` and `runtime/start/`; 5 deliverables)
- [x] the CL-17 and CL-18 leftovers carried by this plan (deliverables 5 and 6) are landed; anchor and view regenerated; message and pair archived

## Follow-Ups

Owed outside: the assembly adapters of `WaitObservation` and `RunCancelPort`, the routes, the clients' rendering of the overdue hold, and the held, `landing_failed` and `condition` acts (`seam_owed`). The `plan-and-epic-control` package is closed done on `main`.
