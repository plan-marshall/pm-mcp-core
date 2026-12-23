# Landing Analysis: PLAN-AR-29 — Recorded-red leftovers

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1194 (merge `3a77b3be82a099c8e83e02c357850d5d3939b432`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-24 from the inbox message `rb-ar-29-recorded-red-leftovers-001.md` (a `/land-spec` run, model `claude-fable-5-2`), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1194 is `merged` at `3a77b3be8` (`ci pr queue-state`; merge-group run 51442888303 succeeded); 17 files, +748/-113. The run reports `deliverables_done=3` of 3. The reading agrees: all 16 lettered conditions met, one of them (D3(c)) with a part that reading cannot show.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A baseline warning does not withhold the row of a debt-only red | shipped | `BaselineRedRow.java:174-222`; `BaselineRedRowTest`, `ChangeLedgerRowStepTest`; ADR `core-build/024` amended |
| D2 A second `baseline_red` row for failures the latest row does not hold | shipped | `ChangeLedgerRowStep.java:540-593`, compared inside the lock transaction; ADR `runtime-job/033` amended |
| D3 A failed settlement step keeps and logs its cause | shipped; the hypothesis on `CuiLogger.error` was refuted by the run, so there are two calls, as the spec foresaw | `ChangeLedgerRowStep.java:373-375`, `SubprocessJobRunner.logFailedStep` |

Outside the declared surface, each disclosed and text only: the Javadoc of `ChangeLedgerRecord` and `RuntimeLogMessages`, ADRs `core-build/017` and `/022`. Each corrects a statement of the old rule.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data.

- **Dispatch:** one read-only leaf per landing — reason: 16 lettered conditions over 17 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 clean but for infos; layer 2 findings — 1 minor, in the landing message and not in the code; layer 3 findings — 1 major older than this plan, 1 false sentence of this plan, 1 false sentence the spec itself left standing, 3 minors. No blocker, and no major introduced by this plan.
- **Re-read by the orchestrator:** the production diff, most of the test diff, and for the major `BaselineRedRow.java:174-232`, `BaselineVerdictEngine.java:95-200`, `FailureFingerprint.java`, `ChangeLedgerRowStep.evaluateVerdict`, `GradleOutputParser.java`, `JvmCategoryPatterns.java:100-185`, `FailureGathering.java:120-200` and the recorded build logs with their expected diagnostics.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | the premises of the three deliverables hold at the base | checked (leaf) | confirms | `BaselineRedRow.java`, `ChangeLedgerRowStep.java` at the parent |
| L1-2 | the run "corrected" a premise that places `BarrierEvaluator` in `pm-runtime`; the spec never says so | checked (leaf) | refutes the message | info |
| L1-3 | the spec forbade a schema change, which left the description of `proof_source` with the old rule | checked | confirms a defect of the orchestrator's spec | L3-3 below |

**Layer 1 verdict:** clean but for infos.

### Layer 2 — Implemented

No condition is unmet, no file is unexplained, and no new test is one that cannot fail.

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor | the message and the pull request call `subsetOfTheLatestRowAppendsNothing` a pin test that passes at the base; it asserts the report text "fingerprints accepted by the row", which the base does not have, so it fails there. A record error, no code is affected | `ChangeLedgerRowStepTest.java:562` |
| L2-2 | info | `concurrentSettlementsStampOnce` pins the read inside the transaction, not the contention for the lock (known from PLAN-AR-28 L2-1) | `ChangeLedgerRowStepTest.java:981` |

**Layer 2 verdict:** findings — 1 minor. That the tests fail at the base is read, not run.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `FailureFingerprint.java` with `BaselineVerdictEngine.occurrencesOnTheBase` and `ChangeLedgerRowStep.evaluateVerdict`; **older than this plan** (PLAN-AR-04, kept there as minor L3-6 without this consequence) | any Maven test failure or any failed Gradle build that is also on the base | the parsers file lines with the run time (`BTest.fails -- Time elapsed: 0.012 s <<< FAILURE!`, `BUILD FAILED in 15s`) and test counts (`Tests run: 51, ...`) as error diagnostics, the fingerprint hashes them unchanged, and one unmatched diagnostic makes the whole red plan-caused. So a failure that stood on the base before the plan gets no `baseline_red` row unless both runs took the same time and ran the same number of tests. Fails closed, but the rule _Baseline Separation_ does not work for its main case | **major** |
| L3-2 | `runtime-job.adoc`, section on the change-ledger row step, added by this plan | a reader of the guide | it says a settlement the recovery runs "reports the reason alone". `JobRecoveryStep.java:342` formats the whole `Failed` record, so the report carries `cause=` with the class and message too; and recovery settles without replacement steps, so it never runs this step | false claim |
| L3-3 | `change-ledger-record.schema.json:183` | a reader of the schema | `proof_source` still says "a readable base with no baseline diagnostic". ADR `core-build/024` names the rewording as owed; the spec had forbidden it. No validation effect | false claim |
| L3-4 | `ChangeLedgerRowStep.java:750` (`unattributedFailingTests`) | debt, failing tests, as many warning lines that look like test failures on both sides, and an adapter that wrongly states coverage is the only failure | failing tests are counted as proven; needs the adapter's fact to be wrong | minor |
| L3-5 | `SettlementStep.java` (`Outcome.Failed`) | a settlement step the assembly implements wraps a fault whose message holds a secret | the cause chain now reaches the log; the duty to keep secrets out stands only on `GateInputs` | minor |
| L3-6 | `RuntimeLogMessages.java:1664`, older than this plan | a reader of the Javadoc | "No later step runs" holds for a failed fate only; the slot release, the private directory and the ledger step still run | minor |

**Points on L3-1 the fix must respect** (read, not run): the category rules ignore case, so Gradle's `FAILURE: Build failed with an exception.`, `Execution failed for task ':x'.` and `BUILD FAILED in 5s` are all error-severity `TEST_FAILURE` diagnostics that are no test-count summary. Findings of a task the parser does not recognise are not filed. With the run time simply removed, those generic lines would match and would alone explain a red of the same task whose real findings are new: a fail-open hole that today is closed only by the differing seconds. Pytest, Jest and TAP file no run time in the recorded logs.

**Layer 3 verdict:** findings — 1 major, 2 false claims, 3 minors.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word of 2026-12-21 covers it, no defect is recorded.
- Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed: true`. The run counts 3 body findings and handled each; the gate's parser does not count them. The Sourcery check was skipped (quota used up).
- Sonar re-read: `count_status: undecidable` (the branch is deleted; the analysis stands at the merged head `be687f2ec`); the run's `0` is **not re-verified**.
- Reported by the run, not caused by it: four tests fail on macOS on `main` (three of `UnitPlacementTest`, `EpicWorktreeTest.deletedWorktreeRecreated`); five tests fail under machine load only.
- No `Co-Authored-By` trailer, on an instruction of the run's session against `CLAUDE.md`.
- `main` moved five times; a local round took 85 to 110 minutes; opened 11:01Z, merged 21:42Z on 2026-12-23.

## Routing and Merge Behavior

- Runner `/land-spec`, one pull request, merged through the merge queue on the second entry. The first was dropped for `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile`, a flaky test the closure and kit epics already know (`landings/PLAN-CL-101.md`, `landings/PLAN-KIT-19.md`).
- Nothing changed in `core.build` or `runtime.job` on `main` between the merge and this record.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1194, `landing` and `plan_marshall_plan_id` stamped
- [x] L3-1, L3-2 and L3-3 staged as PLAN-AR-30 (R22: a major and false claims go to one leftover plan when no staged plan exists); recorded in `epic.md`
- [x] L2-1, L3-4, L3-5 and L3-6 entered in `closing-register.md` (Open)
- [x] The run's points on the assembly (secrets in port faults, warning fingerprints of a check) are read against `doc/plans/owed-outside.adoc`: the `GateInputs` adapter has its row, and the duty stands in the Javadoc of the port the assembly implements; no new row is asked for
- [x] `queue-view.md` regenerated, message, row and spec archived; the charter WS-06 stays for PLAN-AR-30
