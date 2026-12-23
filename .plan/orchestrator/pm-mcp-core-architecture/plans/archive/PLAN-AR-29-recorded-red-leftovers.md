# PLAN-AR-29: Recorded-red leftovers: a baseline warning beside coverage debt, a second baseline_red row with other failures, and the cause of a failed settlement step

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: build-parsers-and-gate-honesty (`done`; this plan reopens no package row of `doc/plans/README.adoc` and touches none)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-29-recorded-red-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Every behaviour of this plan is reachable by a test that fails at the base: write that test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` and `pm-runtime/doc/developer/runtime-job.adoc`, both extended where they state the old rule. ADR `core-build/024` (deliverable 1) and ADR `runtime-job/033` (deliverable 2) are amended in place with a dated amendment section, the form ADR 024 already uses; no new ADR is expected.
- R12: no log record is added. The call that logs `PM_RUNTIME-207` changes (deliverable 3); its template, identifier and level do not.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`, `cui-logging` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the head of `main` at `f8fabe0de` (2026-12-23). Re-read each point at the head you start from and say in the progress note what you found. A line number here may have moved.

## Objective

Make the recorded result of a red gate right in the two cases in which it still blames or holds a good change, and keep the cause of a settlement failure. A gate that is red only because of coverage debt the plan did not cause is recorded as a failed `build` row as soon as the base also shows any warning. A second red run of the same gate on the same tree with other base failures is not recorded, although the merge barrier reads the union of the rows. Both fail closed: neither lets a bad change through. Neither is live before the assembly supplies its `GateInputs` adapter, so this is the time to correct them.

## Provenance

- `landings/PLAN-AR-23.md` (PR #1158, merge `df0043ad6`): L3-2 (deliverable 1) and L3-3 (deliverable 3).
- `landings/PLAN-AR-28.md` (PR #1178, merge `d2ef3cde5`): L3-1 (deliverable 2).
- The orchestrator re-read the open layer-3 minors of PLAN-AR-23, 24, 26, 27 and 28 on 2026-12-23. L3-2 of PLAN-AR-23 is graded major since that reading: its strictness was right while nothing showed that coverage was the only failure, and PLAN-AR-28 deliverable 6 made that a fact the caller supplies.
- The operator's word of 2026-12-23 ("yes") to staging this plan with these three points and to accepting the other ten in `closing-register.md`.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **A baseline warning does not withhold the row of a debt-only red (tests first, R10; PLAN-AR-23 landing L3-2).**
   - Done when: (a) re-read at the head first: `BaselineRedRow.explainsRed` accepts coverage debt only where `verdict.baseline()` is empty, so one warning that is also on the base makes the red a failed `build` row even when `coverageOnlyFailure` is `true`; `BaselineRedRowTest.baselineWarningBesideDebtExplainsNoRed` pins that, and `MavenOutputParser` files every printed warning as a diagnostic. (b) The rule: beside the supplied fact, unchanged-module coverage debt explains the red when no plan-caused diagnostic, no plan-caused coverage failure and no error-severity baseline diagnostic is present; warnings of the base do not matter, because a warning is no failure of the gate. An error-severity test-count summary on the baseline still withholds the row, because it contradicts the fact. (c) The row of such a red states what it rests on: `BaselineRedRow.fromVerdict` gives it the proof source `BASELINE_DEBT_ONLY` and the fingerprints and digest of the debt alone, never those of the warnings. (d) Unchanged and asserted: without the fact the step records a failed `build` row with the report that coverage is not shown to be the only failure, now also when a baseline warning is present; a warnings-only baseline without debt explains nothing; a plan-caused warning beside the debt still gives a failed `build` row (the specification: every diagnostic the base does not show is plan-caused); a red an error-severity baseline diagnostic explains keeps its proof source and its fingerprints. (e) `BaselineRedRowTest` and `ChangeLedgerRowStepTest` prove (b) to (d); the pinned test of (a) is replaced by its opposite, and the new positive cases fail at the base. (f) The Javadoc of `BaselineRedRow`, both developer guides, ADR `core-build/024` (a dated amendment, with its Decision, Alternatives and Consequences brought in line) and item 4 of the job-runtime specification (one sentence in _Verdict_) state the same rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A second `baseline_red` row is written when it accepts failures the latest row does not (tests first, R10; PLAN-AR-28 landing L3-1).**
   - Done when: (a) re-read at the head first: `ChangeLedgerRowStep.stampRed` treats the latest row of the gate as already stamped when it is a `baseline_red` row of the same `worktree_sha` that covers the modules, whatever failures it accepts, while `BarrierEvaluator.coveredByBaseline` takes the union of the fingerprints of all such rows (`BarrierEvaluatorTest.baselineRowsUnionCoverCheck`). (b) The rule: the row is already present only when the latest row also holds every fingerprint the new row would accept; otherwise the new row is appended in the same lock transaction and reported as stamped. The comparison uses the fingerprints of the row `BaselineRedRow.fromVerdict` builds, not a second computation. (c) `ChangeLedgerRowStepTest` proves: other failures on the same gate and tree append a second row and both rows' fingerprints are in the ledger (fails at the base); the same failures and a subset of them append nothing and report the row as already present; a debt-only red after a diagnostic red of the same tree appends its row; two concurrent settlements of the same red still stamp once. (d) ADR `runtime-job/033` (a dated amendment) and `runtime-job.adoc` state the rule and its known consequence: `FreshnessGate` reads the latest row alone, so a module-scoped row appended after a whole-tree row leaves a whole-tree requirement stale until the gate runs again, which fails closed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A failed settlement step keeps and logs its cause (tests first, R10; PLAN-AR-23 landing L3-3).**
   - Done when: (a) re-read at the head first: `ChangeLedgerRowStep.recordRowAfterFailure` returns the first failure as the cause and only the message of the recovery append's own fault, although its suppression comment says the fault "is reported with its cause"; `SubprocessJobRunner.settleRecord` logs `Outcome.Failed.reason()` and never `cause()`, so no stack trace of any failed step reaches the log. (b) The recovery append's fault is attached to the first failure as a suppressed exception; the same instance thrown twice is not attached to itself (`addSuppressed` refuses that) and the step still returns its `Outcome.Failed`. (c) `settleRecord` passes the cause, where there is one, as the exception argument of the `JOB_SETTLEMENT_STEP_FAILED` record; a failure reported as a value is logged as today. The template, the identifier and the level are unchanged, and no secret reaches the log that the reason did not already carry: say in the pull request which exceptions can arrive there. (d) `ChangeLedgerRowStepTest` proves the suppressed fault and the same-instance case, `SubprocessJobRunnerTest` proves with `LogAsserts` that the record is logged with the throwable and without one; the positive cases fail at the base. (e) ADR `doc/adr/035` names each catch by its line, and `CatchAuditAdrTest` checks that: every line number deliverables 1 to 3 move is corrected there, and the row of `recordRowAfterFailure` says how the second fault is kept.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

The plan adds its own entry to `doc/Traceability.adoc` beside the one of PLAN-AR-28, in the same form.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- Not taken here, accepted in `closing-register.md` of the epic: the other ten layer-3 minors of PLAN-AR-23, 24, 26, 27 and 28. Anything the run finds beyond this spec is recorded in its landing message, not built.
- Not changed: `BaselineVerdictEngine` (what is baseline and what is plan-caused), `FreshnessGate`, `BarrierEvaluator`, the change-ledger schema and its format version.
- Owed outside (R24): the production `GateInputs` adapter of `plan-marshall/plan-marshall-mcp` is already a row of `doc/plans/owed-outside.adoc`; this plan changes nothing in what that adapter supplies and adds no row.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included and with no `--timeout`. A build that outlasts the 600 s Bash bound is started in the background and its log read to the end. Every assertion carries a message of 20 to 60 characters.
- `verify -Ppre-commit` also rewrites files on `main` that this plan does not touch (`ShortLandingTest`, `ShortLandingGitPrimitive` with its test, three tests of `runtime/ingest`, seen on 2026-12-23): such a rewrite is not committed here and is named in the landing message.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `BaselineRedRow.explainsRed` returns true for debt only with `verdict.baseline().isEmpty()`, and `fromVerdict` derives the debt-only proof source from the same emptiness — read at `BaselineRedRow.java:167-215`.
- OBSERVED: `baselineWarningBesideDebtExplainsNoRed` asserts that a baseline warning beside debt explains no red with the fact `true` — read at `BaselineRedRowTest.java:246-259`.
- OBSERVED: `Severity` has two values, `ERROR` and `WARNING`; `MavenOutputParser` files a printed warning as a `WARNING` diagnostic — read at `Severity.java` and `MavenOutputParser.java:570-588`.
- OBSERVED: `stampRed` decides `alreadyStamped` from the kind, the `worktree_sha` and the modules of the latest row, not from its fingerprints — read at `ChangeLedgerRowStep.java:528-540`.
- OBSERVED: `BarrierEvaluator.coveredByBaseline` collects the fingerprints of every baseline row of the check and tree — read at `BarrierEvaluator.java:385-397`.
- OBSERVED: `FreshnessGate.latestGateRow` returns the last gate row alone, and `evaluateBaselineRed` asks it to cover the required modules — read at `FreshnessGate.java`.
- OBSERVED: `recordRowAfterFailure` drops the second exception but for its message, and `settleRecord` logs only the reason — read at `ChangeLedgerRowStep.java:346-368` and `SubprocessJobRunner.java:2505-2518`.
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc:112-117` names six lines of `ChangeLedgerRowStep.java`.
- HYPOTHESIS: `CuiLogger.error` accepts a throwable before the `LogRecord` and its arguments also where the throwable is null — confirm or refute at the start (verify-at-outline); a refutation means two calls, one with and one without the exception.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/024-the-fail-closed-verdict-reports-no-debt-and-the-red-needs-a-measured-cause.adoc`
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-job/033-the-change-ledger-rows-are-read-inside-the-append-transaction.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Production code is touched only in `BaselineRedRow.java` (deliverable 1), `ChangeLedgerRowStep.java` (deliverables 1 to 3) and `SubprocessJobRunner.java` (deliverable 3).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: the closure plans in flight on 2026-12-23 (PLAN-CL-61, PLAN-CL-101) may append to `doc/Traceability.adoc`; the run reads the head of `main` first and keeps both hunks.
- Adjacent to: ADR `doc/adr/035` pins lines of other files as well; only the rows whose lines this plan moves are touched.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-29-recorded-red-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
