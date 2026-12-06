# Landing Analysis: PLAN-V2-260 — the closeout of PLAN-V2-222, 223 and 237 (shipped; thirteen deliverables; no layer-3 defect a caller can reach; one false guide sentence and four tests that cannot fail routed to PLAN-V2-141 D7)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #775 (merge commit `810728790`, 2026-12-06T14:54Z; 68 files, +1074 -316)

> Landing record, written by the `analyze` verb on 2026-12-06 (twenty-eighth pass, second act) from the lane's landing
> message `rb-v2-260-closeout-of-222-223-237-self-watch-and-constructor-read-001` (a lead, not a fact; written 15:03Z, after
> the merge), the merged diff `810728790^1..810728790`, the review numbers re-read through `runbook_lane review-gate
> --pr-number 775` at 2026-12-06T15:31Z (0 unresolved threads, 0 body findings, `merge_allowed: true`, equal to the landing)
> and one read-only three-layer leaf. The orchestrator re-read the major and the load-bearing minors at their lines (below).
> The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`; no build, test or mutation run was repeated here.
> The message is incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1-D4 the self-watch (containment Q1 (A), the sweep stamp Q2 (A), the run-and-tick thread, the heartbeat) | shipped; the tests read can fail; two statements stronger than the code (L2-1, L3-2) | `RuntimeSelfWatch.java:218` (three named exceptions), `Heartbeat.java:137-178` (`touch()`, `age()`), `PeriodicSweep.java:166,212,243`; `survivesAFailedCheck`, `judgesFromRegistrationAndStops`, `pinsTheThresholdBoundary`, `shouldTickAndRunOncePerPeriod` |
| D5-D8 end-fate release (Q3 (B), the record before the document write, the dead waiting worker) | shipped-as-specified | `EndFateEvidence.java:133` (named `UncheckedIOException` becomes `Look.Unreadable`), `ModelSlotScheduler.java:340-350`, `LeaseRecoveryStepTest`; the base-sha clause of 8(a) could not be met as worded (spec, see layer 1) |
| D9-D11 the stall clocks (Q4 (A)) | shipped-as-specified | `SleepSpanObserver.java`, `StalledScopeDetector.java:268-269`, `BootTimeTicker`; `SleepSpan` and the `PauseSlices` guard removed |
| D12 the specification and the writer rule (Q5 (A) narrow) | shipped; the production narrowing is **not** documents-only (L1-1) | `JobConfinementComposer.java` (+23), `job-runtime/02:18`, ADR `runtime-job/020` |
| D13 the `pm-workflow` closeout (the engine refusal order, the order-insensitive digest, ADR `workflow-plan/029`) | shipped-as-specified | `WorkflowEngine.java:437,733-742`, `PlanFacts` digests sorted (`:296,:326`), `RoleGrader` Javadoc `:197-204` |

Files the diff touched that no deliverable explains (named by the leaf): `WorkerEgressProxy.java` (`:499`, `:526`, `new byte[] {` to `new byte[]{`,
a gate rewrite; **PLAN-V2-198 also edits that file, conflict confined to those two lines**, re-read), `ConfinementSelfCheckTest`,
`LaunchReportTest`, `SelfCheckResultTest`, `WorkerEgressProxyAddressTest`, `IdentifierGeneratorTest` and three `throws IOException` to
`throws Exception` edits in `JobConfinementComposerTest`. The narrative names only `pm-provider-git` and `status.schema.json` as
surface drift. The spec wants a rewrite of a file that is not the plan's goal in its own commit; the squash hides the split (not shown by reading).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`), one landing per leaf; it read the
  diff, the changed code, tests, ADRs and guides, ran no build and wrote nothing.
- **Orchestrator re-reads** (at `810728790`): `runtime-start.adoc:646-654`, `RuntimeSelfWatch.java:210-224`, `Heartbeat.java:130-182`,
  `PeriodicSweep.java:43-47,243-252`, `JobConfinementComposer.java:440-448,476-486`, and the `WorkerEgressProxy.java` diff (two lines).
  Points not re-read: the test line numbers, `EndFateEvidence`, the engine, `SleepSpanObserver` and every conformance row;
  `RuntimeLogMessages.java` (the text "was last stamped %s ms ago") and `audit-record.schema.json:23` are the leaf's reading.
- **Verdict:** layer 1 findings (one minor); layer 2 findings (**one major**, eight minors); layer 3 **no defect a caller can reach**
  (six minors, two infos confirming the reading). No blocker.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The Q5 (A) premise: the spec presents the writer-rule answer as documents, Javadoc and a test, and the D13 Done-when bullet says no production behaviour changes; main contradicts it: the composer enforced (B) (`writerKeepsInsideRootEntry`, ADR `runtime-job/020` "stays writable for ... writer workers"), so (A) needed the +23-line narrowing of a sandbox write set. The operator chose (A), so it is authorised, but the Done-when text does not say so | checked | refutes (minor) | `doc/specification/job-runtime/02-confinement-and-environment.adoc:18` |
| L1-2 | The HYPOTHESIS "nothing in this repository calls `RuntimeSelfWatch.start()`/`stop()`" holds on main; with Q1 (A) the restart after an abnormal thread death depends on a caller that does not exist here, and 2(c)'s "the outline records whether the cleared case is reachable" is answered in no document | checked | confirms | `RuntimeSelfWatch.java:168-171` |
| L1-3 | The base-sha evidence clause of 8(a) is a statement to record, not a Done-when condition; the narrative section 9 records that it could not be met | checked | confirms | spec D8(a) |

**Layer 1 verdict:** findings — 1 minor; no layer-1 claim is persisted (the spec is archived by this landing).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|-----------|--------------------|---------------------------------|---------|
| D1-D4 | see above | six named mutation tests read can fail on the thing they name (`survivesAFailedCheck`, `judgesFromRegistrationAndStops`, `pinsTheThresholdBoundary`, `shouldTickAndRunOncePerPeriod`, `shouldReadTheOutcomeOfItsOwnObservation`, `shouldNotAnchorOnAFailedConstructorRead`) | **L2-1 (major)**; the Q1 decision itself is pinned by no test (L2-2); the watch loop's call to `check()` is unpinned (L2-3) | checked |
| D5-D8 | see above | `runsARealAuditSinkInsideTheStoreTransaction` also passes if the append precedes the transaction; two crash-window cells `assumeFalse(isWritable)` and are skipped on a root-run CI | `noJobIdIsRefusedByTheStore` fails only on a mutation of the store's refusal (the lane says so; honest) | checked / mutation log ids not shown by reading |
| D9-D11 | see above | `shouldConstructWithThePublicConvenienceConstructors` pins the observer of the three-argument detector, not its sink (L2-4) | the message "the residual is 60 s at the 8-hour input" sits on a `600L` assertion (trivial) | checked |
| D12-D13 | see above | the writer narrowing's test fails on the old behaviour | the `audit-record.schema.json` description (the lane's own residue) | checked |

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| **L2-1 (major)** | The guide's Episode rule says a report that throws is logged as `PM_RUNTIME-157` "so a hung heartbeat is never left unreported" (`runtime-start.adoc:651-652`). After Q1 (A) only `IllegalStateException`, `IllegalArgumentException` and `UncheckedIOException` are logged (`RuntimeSelfWatch.java:218`, re-read); any other `RuntimeException` ends the watchdog thread, and the guide, ADR 021 and ADR 020 record no Q1 answer (it is in Javadoc only). The narrative's "no stronger sentence" and R14 (guide, ADR and Javadoc agree) are not met | checked (re-read) | refutes (a false claim; routed) |
| L2-2 | No test pins the Q1 (A) decision: `scheduledRun` is exercised only with `IllegalStateException` (`PeriodicSweepTest.java:340-388`); the `IllegalArgumentException` and `UncheckedIOException` arms and an unnamed exception escaping are untested; a mutation widening the catch back to `Throwable` survives (the same for `RuntimeSelfWatch.check`) | checked | refutes (a test that cannot fail on what it names; routed) |
| L2-3 | `startsANamedDaemonThreadAndRestarts` leaves the `watch()` loop's call to `check()` and the new `isAlive` branch of `start()` unpinned; deleting `check()` from `watch()` survives (the lane names only the liveness path as the stated limit) | checked | refutes (routed with L2-2) |
| L2-4 | The project-level and the step-level `touch` (`PeriodicSweep.java:212`, `:243`) are redundant in the one-step fixture, so dropping either alone passes `shouldRefreshTheHeartbeatBetweenProjectsOfALongRun`; the three-argument detector's sink is not pinned (see above) | checked | refutes (routed) |
| L2-5 | `WorkflowEngineTest` (`:149`): the added assertion on `ProgressAwakeClock.NONE.lastAwake` is vacuous, as the lane says (F11), but the test as a whole can fail on the engine mutation (with the NONE guard removed the default supplier hits the new empty-project `IllegalArgumentException`): the residue statement "fails on the seam, not the engine" overstates | checked | confirms (minor, record) |
| L2-6 | `audit-record.schema.json:23` still says "a machine-level record carries os_principal only", which `12-machine-stores.adoc:308-309` now contradicts in the rendered section (the lane's own residue, true) | checked (the leaf's read) | refutes (a false sentence; routed with L2-1) |

**Layer 2 verdict:** findings — 1 major (L2-1), 1 test-that-cannot-fail group (L2-2 to L2-4), and minors.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 `Heartbeat.age()` counts from the last touch but the dump says "last stamp" | `Heartbeat.java:178` (re-read), `RuntimeLogMessages.java:1311-1322` (the leaf's read), `Snapshot.age` `:102` | a sweep run touches until t, then hangs | the dump prints about 61000 ms ago while the last stamp is much older and the "last thread" is the tick thread: the logged figure is false for the sweep heartbeat | minor (a false text; routed in D7(b)) |
| L3-2 `touch()` does not raise the episode counter | `Heartbeat.java:137,161-166` (re-read) | project A blocks over 60 s and is dumped, finishes and touches; project B then blocks in the same episode | `check()` stays empty so no second dump follows while `late()` reports it late; ADR 020 and the guide (`:668`) say a blocked project "is dumped", true for the first hang per episode only | minor (routed as a statement; the behaviour is recorded as open) |
| L3-3 `PeriodicSweep` Javadoc says a step that throws one of the runtime exceptions the containment names is contained | `PeriodicSweep.java:45`, `:247-250` (re-read) | a step throws an `Error` | `sweep()` still contains every `Throwable` through `exceptionally` (pre-existing, not a new catch); Q1 (A) was applied to `scheduledRun` only | minor (routed, D7(d)) |
| L3-4 the allow side keeps an inside-root `write_paths` entry when `contains()` holds, `contains()` being normalised-`startsWith` OR real-`startsWith` | `JobConfinementComposer.java:444-448,478-484` (re-read) | an operator-named entry `<worktree>/link` whose link points at `<root>/sub` | it passes by its normalised path; a sandbox that follows the link makes the checkout subdirectory writable, against ADR `runtime-job/020` "never widens to the checkout"; needs an operator-named entry and a symlink made by a writer; no test covers a link or the no-worktree writer | minor (kept in this record; a security-adjacent lead) |
| L3-5 `RuntimeSelfWatch.watchdogThread()` returns a `@Nullable Thread`; `SleepSpanObserver.lastObservationFailed()` is read by tests only; the ctor seam `RuntimeSelfWatch(Ticker, @Nullable Consumer)` repeats the test-only-production pattern D10(f) removed from `SleepSpan` | `RuntimeSelfWatch.java:271,145`, `SleepSpanObserver.java:164` | — | CLAUDE.md "never a `@Nullable` return" | minor |
| L3-6 an unnamed `RuntimeException` or `Error` in `check()` leaves `watch()` without the `compareAndSet` cleanup: the thread dies with the default handler and no `PM_RUNTIME` record, `running` stays true | `RuntimeSelfWatch.java:286` | an unexpected exception | the behaviour the operator decided (Q1 (A)); detection falls to the other heartbeat going late | info (decided) |

**Layer 3 not shown by reading:** the mutation log ids of 7(a) and 7(b) (`111713`, `111728` and the others), whether the scanner for the assertion
messages passes, whether the two root-skipped crash-window cells run on the CI, and the commit split of the gate rewrites (a squash).

**Layer 3 verdict:** no defect a caller can reach; findings — 6 (5 minors, 1 info decided by the operator).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | never catch or throw generic `Exception`/`RuntimeException`/`Throwable` in production code | conforms | the new catches name types: `RuntimeSelfWatch.java:218`, `PeriodicSweep.java:166`, `EndFateEvidence.java:133`, `BootTimeTicker.java:135`; the `S1181` suppression was removed |
| CLAUDE.md Code Standards | absence is `Optional`, never a `@Nullable` return | deviates (minor) | `RuntimeSelfWatch.java:270-271` |
| CLAUDE.md Code Standards | assertion messages 20 to 60 characters; no AAA comments; no Mockito; generators | conforms | measured in the added lines; the scanner was not run by the leaf |
| spec Done-when | no sleep in tests | conforms | none in the added test lines |
| CLAUDE.md Code Standards | every `LogRecord` logged is asserted by its constant (R12) | conforms | no record added; `PERIODIC_SWEEP_RUN_FAILED`, `SELF_WATCH_CHECK_FAILED` asserted by constant |
| CLAUDE.md Dependency Rules; pre-1.0 | no dependency added, no shim | conforms | `SleepSpan(Instant, Duration)` removed, no overload kept for `LeaseRecoveryStep` |
| spec Done-when / R14 | no sentence stronger than the code; guide, ADR, Javadoc and test agree in one commit | deviates | L2-1, L3-1 to L3-3 |
| spec Done-when | a rewrite of a file that is not the plan's goal in its own commit | not_shown_by_reading | a squash |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-4 the symlink entry that passes the writer's allow side | minor | `JobConfinementComposer.java:444-484` |
| L3-5 the `@Nullable` return, the test-only seam and `lastObservationFailed()` | minor | `RuntimeSelfWatch.java:271,145`, `SleepSpanObserver.java:164` |
| L3-6 an unnamed exception ends the watchdog thread (decided, Q1 (A)) | info | `RuntimeSelfWatch.java:286` |
| L2-5 the vacuous `NONE.lastAwake` assertion beside a test that can fail on the engine | minor | `WorkflowEngineTest.java:149` |
| the root-skipped crash-window cells and the unproved ordering of `runsARealAuditSinkInsideTheStoreTransaction`; the unchecked mutation log ids | minor | `LeaseRecoveryStepTest.java:212,496,690` |
| the "60 s residual" message on a `600L` assertion | minor | `StalledScopeDetectorTest.java:1117` |
| the gate rewrites of `WorkerEgressProxy` (two lines) and five test files not in the plan's surface | minor | `WorkerEgressProxy.java:499,526` |
| the liveness-replacement path of `start()` (a dead-but-registered thread) is untested; D7(c) is a store-refusal control (both accepted by the lane) | minor | `RuntimeSelfWatchTest.java:250`, `LeaseRecoveryStepTest.java:496` |
| no `EndFateEvidenceTest` was added, only the step-level cell | info | `EndFateEvidence.java:133` |

## Metrics and Anomalies

- Tokens: `unknown`. Duration: the message is timed 15:03Z, the merge 14:54Z (the message follows the merge).
- Anomalies: the daemon was never reachable (`preflight down`), so every build was `in_process_fallback`; a seed-dependent `BuildLogBoundsTest` flake in `pm-core` and one Maven Central `HTTP 429` on the Quarkus BOM, both re-run green; the mailbox read `no_mailbox` on all three reads (never delivered, not an empty mailbox); six read-class shell operations by the lane; a stale-executor question asked and answered at refine ("regenerate now").

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `7da453f94` and every finding was handled in `f5cf7ec2b` (12 inline + 1 nitpick; 12 threads replied and resolved); no re-trigger for the later heads; Sourcery refused on its monthly quota (optional). Re-read at 2026-12-06T15:31Z: 0 unresolved threads, 0 body findings, `merge_allowed: true`, `all_handled`: equal to the landing (0 and 0). `review_body_findings_handled` is not re-verified.
- CI/merge: `verify -Ppre-commit` ran on the merge head `d1f3e0c1c` (14 188 tests); merged through the queue at 14:54Z.
- Sonar: the landing says `sonar_open_new_issues=0`, `quality_gate_status=ok`, rules `none`; the lane's `sonar-gate` read `no_open_issues` at the merge head. **Not re-read here** (the Sonar read was not run this pass); the landing's six earlier findings were fixed in `3be74df20`.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `775`; `landing` `landings/PLAN-V2-260.md`; `plan_marshall_plan_id` `rb-v2-260-closeout-of-222-223-237-self-watch-and-constructor-read`
- [x] epic.md narrative: the 260 D13 and the lane entries retired into this record; the closeout appended as D7 of the staged PLAN-V2-141
- [x] the message archived; the pair PLAN-V2-260 archived; resume anchor and `queue-view.md`

## Follow-Ups

Routed by the default plan profile and the practice of the earlier passes (a landing's closeout is appended to an open staged plan):
the false guide sentence and the Q1 record (L2-1), the three statements stronger than the code (L3-1 to L3-3), the false schema
description (L2-6) and the four tests that cannot fail on what they name (L2-2 to L2-4) are **Deliverable 7 of PLAN-V2-141**
(seven deliverables, past the soft cap of about six, recorded rationale: it is the one staged plan on the test design and this is
one landing's closeout of tests and statements). The minors above stay in this record. The operator's open decisions this landing
leaves: whether `touch()` should open a new episode (L3-2), and whether the symlink lead (L3-4) is worth a fix plan.
