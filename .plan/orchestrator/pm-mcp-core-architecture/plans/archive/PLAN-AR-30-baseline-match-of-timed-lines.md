# PLAN-AR-30: A failure that is already on the base is recognised although the run time and the test counts differ

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: build-parsers-and-gate-honesty (`done`; this plan reopens no package row of `doc/plans/README.adoc` and touches none)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-30-baseline-match-of-timed-lines.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Write the test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` (the section on the failure fingerprint and the baseline verdict) and `pm-runtime/doc/developer/runtime-job.adoc`. ADR `core-build/016` says "nothing else is normalised" and ADR `core-build/017` builds on it: both are amended in place with a dated amendment section, the form ADR `core-build/024` uses; no new ADR is expected.
- R12: no log record is added, and no template, level or identifier is changed; deliverable 4 corrects the Javadoc of one record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the head of `main` at `0c3112252` and again at `7bc7ed3ac` (2026-12-24, after #1206, #1207, #1212, #1213 and #1214: of the declared surface only `doc/Traceability.adoc`, ADR `doc/adr/035` and `ConfigFileKindPinTest` moved, none of them at a point named here). Re-read each point at the head you start from and say in the progress note what you found. A line number here may have moved.

## Objective

Make _Baseline Separation_ (Job Runtime, Gate Honesty Verification, item 4) work for its main case. A red gate whose failures all stood on the base before the plan is meant to be recorded as `baseline_red`. The Maven and Gradle parsers file lines that carry the run time or the test counts as error diagnostics, the fingerprint hashes those lines unchanged, and one diagnostic without a match on the base makes the whole red plan-caused. So the same failing test on both sides is blamed on the plan unless both runs took the same time and ran the same number of tests. The error fails closed. **The fix must not open the other direction: after it, no failure of the plan may pass as the base's that is caught today.** The step is not live before the assembly supplies its `GateInputs` adapter, so this is the time.

## Provenance

- `landings/PLAN-AR-29.md` (PR #1194, merge `3a77b3be8`): L3-1 (deliverables 1 and 2), L3-2 and L3-3 (deliverable 3).
- `landings/PLAN-AR-04.md` L3-6 named the volatile detail as a minor; its consequence for the whole red was found on 2026-12-24.
- `landings/PLAN-AR-29.md` L3-6 (deliverable 4), folded in at the cleanup of 2026-12-24: the code refutes the sentence, and PLAN-KIT-07 (#1192), which was changing the file, has landed.
- Orchestrator's decision of 2026-12-24 (confidence 80, above the threshold of 70): the closed forms a build tool prints are compared without their run time and counts. The alternative ADR `core-build/016` rejected, removing every number, stays rejected.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **The same failure on both sides matches although the run time and the test counts differ (tests first, R10).**
   - Done when: (a) re-read at the head first and prove with a test that fails at the base: a recorded failing Maven log and a recorded failing Gradle log, each parsed twice, the second time with other run times and with one more passing test, give plan-caused diagnostics although no failure is new. (b) The rule for run times: the run time of the lines the build tool itself prints (Maven's `Time elapsed: N s`, also where it is part of a `Tests run:` line, and Gradle's `BUILD FAILED in ...` in all its unit forms) takes no part in the fingerprint. The forms are a closed list stated in one place; every other number, and a run time inside an assertion message, stays part of the value. (c) The rule for test counts: a test-count summary (`TestCountSummaries.isSummary`) whose failing count is not above the base's is not plan-caused because its totals differ; one whose failing count is above the base's, or that the base has no counterpart for, stays plan-caused. (d) An envelope of `FailureGathering` and the diagnostic it came from still have one fingerprint (`FailureEnvelopeFingerprintParityTest`), and the stored message keeps its run time; a failure of the classes `review`, `analysis`, `merge_conflict` and `qgate` keeps the fingerprint it has today. (e) The three pinned digests of `baseline-verdict-cases.json` and every expected parser output below `ported/build` are unchanged. (f) The step proves it end to end: `ChangeLedgerRowStepTest` settles the Maven case of (a) and finds a `baseline_red` row, where the base writes a failed `build` row. (g) Every other parser family (pytest, Jest, TAP, ESLint, TypeScript, npm) is checked for a run time or count in what it files, against its recorded logs; the result is stated in the pull request, and a family that files one is covered by the rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A line that only says the build failed explains no red (tests first, R10).**
   - Done when: (a) re-read at the head first: `BaselineRedRow.explainedByBaselineError` accepts any error-severity baseline diagnostic that is no test-count summary, and the Gradle parser files `FAILURE: Build failed with an exception.`, `Execution failed for task ':x'.` and `BUILD FAILED in 5s` as such. (b) The rule: a generic result line of the build tool is evidence that the build failed and not of what failed; a red whose baseline diagnostics are such lines alone is not explained and stays a failed `build` row, with a report that says so. (c) Tests prove: the plan and the base fail in the same Gradle task, the plan's own findings are lines the parser does not recognise, and no `baseline_red` row is written, with equal and with different run times (with equal run times it fails at the base); a red with a located baseline error beside the generic lines still gets its row; a new failing test beside an old one stays plan-caused for Maven and for Gradle. (d) The count of proven failing tests in `ChangeLedgerRowStep.unattributedFailingTests` counts failing tests and not lines: one old failing test that prints two matching lines never covers a second failing test whose own lines were not filed. (e) The generic Maven lines (`Failed to execute goal ...`) are examined for the same hole and the result is stated in the pull request.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The documents state the rule, and two false sentences are corrected.**
   - Done when: (a) item 4 _Verdict_ of the job-runtime specification, the developer guide `core-build.adoc`, ADRs `core-build/016` and `/017` and the Javadoc of `FailureFingerprint` state the rules of deliverables 1 and 2; no document still says that nothing but whitespace is normalised, and the Javadoc's promise about "a volatile detail" says which details. (b) The description of `proof_source` in `change-ledger-record.schema.json` says "no error-severity baseline diagnostic", its pin in `ConfigFileKindPinTest` is updated with the reason, no format version changes, and ADR `core-build/024` no longer names the rewording as owed. (c) `runtime-job.adoc` states correctly what the recovery reports of a failed settlement: `JobRecoveryStep` formats the whole `Failed` outcome, so the class and message of the cause are in it and no stack trace, and the recovery runs without replacement steps, so it never runs `CHANGE_LEDGER_ROW`.
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: documenter
4. **The Javadoc of log record PM_RUNTIME-207 says which steps run after a failed settlement step.**
   - Done when: The Javadoc of `RuntimeLogMessages` `JOB_SETTLEMENT_STEP_FAILED` (identifier 207) no longer says that no later step runs. It states what `JobSettlement.settle` does at the head: after a failed fate no step runs, and after any other failed step the slot release, the job's private directory and the change-ledger row still run (`JobSettlement.runsAfterFailure`) and the others are skipped. The row of the record in `doc/log-messages/pm-runtime.adoc` and the sentences on it in `runtime-job.adoc` and ADR `runtime-job/006` are read for the same statement and corrected only where they make it. The template, the level and the identifier of the record are unchanged, so no test changes.
   - Skills: pm-dev-java:javadoc
   - Persona: documenter

The plan adds its own entry to `doc/Traceability.adoc` beside the one of PLAN-AR-29, in the same form.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **When in doubt a failure is the plan's.** A case in which the comparison cannot tell stays plan-caused.
- Not changed: what the parsers file and its text (the expected outputs are ported from the original), `FreshnessGate`, `BarrierEvaluator`, every format version. Fingerprints stored before this plan are not migrated (pre-1.0, no compatibility shim).
- Not taken here, kept in `closing-register.md` of the epic: PLAN-AR-29 L2-1, L3-4 and L3-5. Anything the run finds beyond this spec is recorded in its landing message, not built.
- Owed outside (R24): the production `GateInputs` adapter of `plan-marshall/plan-marshall-mcp` is already a row of `doc/plans/owed-outside.adoc`; this plan adds no row.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included and with no `--timeout`. A build that outlasts the 600 s Bash bound is started in the background and its log read to the end. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests) and `EpicWorktreeTest.deletedWorktreeRecreated` fail; `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` is flaky and can drop the pull request from the merge queue.
- ADR `doc/adr/035` names each generic catch by its line and `CatchAuditAdrTest` checks that: line numbers this plan moves are corrected there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `FailureFingerprint.normalize` applies Unicode NFC, collapses whitespace and strips the ends, and nothing else — read at `FailureFingerprint.java`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `FailureFingerprint.normalize` is NFC, whitespace runs to one blank, strip; unchanged since 0c3112252
- OBSERVED: the expected Maven diagnostics hold `probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!` as an error-severity `TEST_FAILURE` — read at `ported/build/maven/maven-epilogue-maven3.txt:12`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `maven-epilogue-maven3.txt:12` holds the line with `Time elapsed: 0.012 s` as ERROR TEST_FAILURE
- OBSERVED: the expected Gradle diagnostics hold `FAILURE: Build failed with an exception.`, `Execution failed for task ':test'.` and `BUILD FAILED in 15s` as error-severity `TEST_FAILURE` — read at `ported/build/gradle/gradle-test-failure.txt:14-16`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `gradle-test-failure.txt:14-16` holds the three generic lines as ERROR TEST_FAILURE
- OBSERVED: `ChangeLedgerRowStep.evaluateVerdict` hands every parsed diagnostic to the engine and filters none — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `ChangeLedgerRowStep.evaluateVerdict` (:734) maps every diagnostic to its relative path and filters none
- OBSERVED: `BaselineRedRow.fromVerdict` returns no row as soon as one diagnostic is plan-caused — read at `BaselineRedRow.java`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `BaselineRedRow.fromVerdict` returns empty as soon as `planCaused` is not empty
- OBSERVED: `unattributedFailingTests` compares the number of matching `TEST_FAILURE` diagnostics that are no summary with the measured failing count — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `ChangeLedgerRowStep.unattributedFailingTests` (:750) counts matching TEST_FAILURE diagnostics that are no summary against `measured.failed()`
- OBSERVED: `FailureGathering.fromBuild` computes the envelope's fingerprint with the same function from the prepared message — read at `FailureGathering.java`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `FailureGathering.fromBuild` (:155-159) calls `prepareMessage` and `FailureFingerprint.of` with the build class
- OBSERVED: `JobRecoveryStep` formats `step.outcome()` and settles with `JobSettlement.of(store, lockManager)`, which has no replacement steps — read at `JobRecoveryStep.java:333-342`.
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: `JobRecoveryStep.java:333-342` (package `runtime.start`) settles with `JobSettlement.of(store, lockManager)` and formats `step.outcome()`
- HYPOTHESIS: a Gradle task whose findings the parser does not recognise (for example a style check) leaves only the generic lines as diagnostics — confirm or refute with a log at the start (verify-at-outline); a refutation leaves deliverable 2(b) as a guard with a constructed case.
  - verdict: unverifiable | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no recorded Gradle log holds a task whose findings the parser drops; the two logs with generic lines also hold test failures; the run needs its own log
- HYPOTHESIS: the recorded pytest, Jest and TAP logs file no run time and no count — confirm or refute at the start (verify-at-outline); a refutation widens the closed list of deliverable 1(b).
  - verdict: corroborated | checked_at: 7bc7ed3ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the diagnostics of the recorded pyproject, npm-jest, npm-tap, npm-eslint, npm-typescript and npm-errors outputs hold no run time and no count; the pytest summary line is not filed

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FailureFingerprint.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdictEngine.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/TestCountSummaries.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FailureFingerprintTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FailureEnvelopeFingerprintParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictMatchTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/016-the-failure-fingerprint-normalises-the-message-once.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/024-the-fail-closed-verdict-reports-no-debt-and-the-red-needs-a-measured-cause.adoc`
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: no running plan that was seen on 2026-12-24 at `6cb93821a`; every plan appends to `doc/Traceability.adoc`, so the run reads the head of `main` first and keeps both hunks.
- Adjacent to: the parsers of `core.build` are read, not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-30-baseline-match-of-timed-lines.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
