# Landing Analysis: PLAN-AR-30 — A failure that is already on the base is recognised although the run time and the test counts differ

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1219 (merge `1e5cc97efa3234ca6ae3646113b95d40ed8893ee`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-24 from the inbox message `rb-ar-30-baseline-match-of-timed-lines-001.md` (a `/land-spec` run, model `claude-fable-5-2`), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1219 is `merged` at `1e5cc97ef`, parent `459a49685`; 27 files, +2654/-93; all required checks green. The run reports `deliverables_done=4` of 4. The reading agrees for every lettered condition but one: D2(b) is met for a Gradle build with one failed task and not for one with several (L3-1).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The same failure matches although run time and test counts differ | shipped | `BuildToolLines.withoutRunTime`, `TestCountSummaries.counts`, `BaselineVerdictEngine.consumeSummary`; `BaselineVerdictRecordedLogTest`, `ChangeLedgerRowStepTest.sameMavenFailureInASecondRunIsBaselineRed` |
| D2 A line that only says the build failed explains no red | shipped, D2(b) in part | `BuildToolLines.isGenericResult`, `BaselineRedRow.explainedByBaselineError`, `BuildToolLines.failingTests`; gap: L3-1 |
| D3 The documents state the rule, two false sentences corrected | shipped; three new sentences are not true of the code (L3-3) | item 4 _Verdict_, `core-build.adoc`, ADRs 016, 017 and 024, `change-ledger-record.schema.json`, `runtime-job.adoc` |
| D4 Javadoc of PM_RUNTIME-207 | shipped | `RuntimeLogMessages.JOB_SETTLEMENT_STEP_FAILED` says what `JobSettlement.settle` does |

No file is without a deliverable.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data.

- **Dispatch:** one read-only leaf per landing — reason: 16 lettered conditions over 27 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 one contradiction of the orchestrator's spec; layer 2 one condition met in part; layer 3 2 majors (both opened by this plan, because the spec asked for the two halves of it), 3 false claims, 2 minors. No blocker.
- **Re-read by the orchestrator:** all production code of the diff, `GradleOutputParser`, `JvmCategoryPatterns`, `NpmErrorParser`, `MavenOutputParser.filedDiagnostic`, `BuildLogParsers`, and every document sentence named below. L3-1 was found by the orchestrator and the leaf independently of each other. The words of Gradle 9.8.1 were read in its own class (`BuildExceptionReporter`: `%s failed with an exception.`, with `Task` as the subject); no recorded log holds them.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | the objective says no failure of the plan that is caught today may pass as the base's; at the base the run time of `BUILD FAILED in …` was what caught, by accident, every cause the Gradle parser does not file. D1(b) removes it, and D2(c) asks for a row beside any located base error | checked (leaf, orchestrator) | refutes the spec's consistency | a defect of the orchestrator's spec, not of the run; L3-2 is its consequence |
| L1-2 | both hypotheses of the spec | confirmed by the run (Gradle with a run of 9.8.1) | confirms | landing message |

**Layer 1 verdict:** findings — 1 contradiction.

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | with L3-1 | D2(b) asks that a red whose baseline diagnostics are generic result lines alone is not explained; the closed list lacks two lines Gradle prints | `BuildToolLines.java:138-146` |
| L2-2 | info | Residue 2 of the message says a second cause the parser does not file leaves no evidence; it does not say that this plan newly lets it pass | landing message |

**Layer 2 verdict:** findings — one condition met in part. That the tests fail at the base is read, not run.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `BuildToolLines.java:138-146` (`isGenericResult`) | plan and base fail in the same two Gradle tasks (`--continue`, or a parallel build), and the plan adds a finding of a tool the parser has no pattern for | Gradle prints `1: Task failed with an exception.`; the parser files it (the pattern `FAILED` ignores case), the list of generic lines does not hold it, so it explains the red and a `baseline_red` row is written for a failure of the plan. The same with one task and `--stacktrace` (`org.gradle.api.tasks.TaskExecutionException: Execution failed for task …`). Before this plan it was open for equal run times only | **major** |
| L3-2 | `GradleOutputParser.java:290` with `BaselineRedRow.explainedByBaselineError` | the base does not compile (`error: cannot find symbol`) and the plan adds another compile error outside the pattern list (`error: missing return statement`) | the parser drops the new error, every other line matches, the located old error explains the red, and the row is written. The same with an old failing test beside a failing task whose findings are not filed. Before this plan it was open for equal run times only | **major** |
| L3-3 | `BuildToolLines` Javadoc and ADR `core-build/016` ("with or without the `--`"); ADR `core-build/024:41` ("error-severity, non-summary baseline diagnostic"); ADR `core-build/017` and `core-build.adoc` ("such a task gets no `baseline_red` row", "leaves those three lines alone") | a reader | without `--` only the form `<method>(<class>)` is read; the generic lines are excluded too; L3-1 and L3-2 refute the third | false claims |
| L3-4 | `BuildToolLines.failingTests` | a repeated test that fails at two lines | counted as two tests, against "one test has at most one entry in each group". No wrong row could be built from it, because the lines of a second new test are filed and plan-caused | minor |
| L3-5 | `BuildLogParsers.isTestCountSummary` and the method of `Parser` | — | the change removed the only production caller; tests alone call them | minor |

**Layer 3 verdict:** findings — 2 majors, 3 false claims, 2 minors. The step is not live before the assembly supplies its `GateInputs` adapter, so no wrong row was ever written.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word of 2026-12-21 covers it, no defect is recorded.
- Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed: true`. The run counts 4 body findings and handled each; the gate's parser does not count them.
- Sonar re-read: `count_status: undecidable` (the branch is deleted; the analysis stands at the merged head `328e09120`); the run's `0` is **not re-verified**.
- No reviewer saw the last commit `328e09120`; the run says so.
- Reported by the run, not caused by it: the four tests that fail on macOS on `main`.

## Routing and Merge Behavior

- Runner `/land-spec`, one pull request, merged through the merge queue on the first entry.
- Nothing changed in `core.build` or `runtime.job` on `main` between the merge and this record.

## Residue of the run, dispositioned

- 1 (no execution scope, no count for an unmeasured run), 4 (equal totals of two modules) and 5 (located lines of an erroring test): fail closed or need a cut log; kept here, entered in `closing-register.md`.
- 2 (a cause the parser does not file): L3-2, staged.
- 3 (a generic result line beside coverage debt): fails closed; entered in `closing-register.md`.
- 6 and 7: observations on the machine and the runner; no work of this epic.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1219, `landing` and `plan_marshall_plan_id` stamped
- [x] L3-1 and L3-2 (deliverable 1) and L3-3, L3-4 and L3-5 (deliverable 5) staged in PLAN-AR-31 (R22: a major and false claims go to one leftover plan when no staged plan exists)
- [x] `closing-register.md`: PLAN-AR-04 L3-6 and PLAN-AR-29 L3-6 marked landed; the residue points entered
- [x] `queue-view.md` regenerated, message, row and spec archived; the charter WS-06 stays for PLAN-AR-31
