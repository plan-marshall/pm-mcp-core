envelope_version=1
sender_type=plan
sender_id=rb-ar-29-recorded-red-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-23T21:44:19Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-29-recorded-red-leftovers
epic=pm-mcp-core-architecture
pr=#1194
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2304
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: s6, R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24. Read completely at
setup in revision s6 (2026-12-22). R12 not triggered: no log record added (PM_RUNTIME-207 keeps template, identifier
and level).

Executor and lane: executor 0.1.2304, lane 0.1.2312 (`executor-skew` answered `skew`; the versions differ in the last
number by 8, so the run continued, as the owner decided on 2026-12-22).

Merge commit: `3a77b3be82a099c8e83e02c357850d5d3939b432` (PR #1194, through the merge queue, on its second entry;
finding l). Branch `fix/ar-29-recorded-red-leftovers` deleted
locally and remotely, worktree removed without force, `main` pulled. One pull request; no documentation pull request
was needed (no requirement, `cross-cutting.adoc` or shared specification changed).

The pull request body is the surviving record of the evidence (failing assertion messages, log names). The log names
below are files under `.plan/local/plans/NO_PLAN/build-results/` of the main checkout.

## Deliverables

All three are built. None is reported as not built.

1. **A baseline warning does not withhold the row of a debt-only red** (`0287fdf30`). `BaselineRedRow.explainsRed`
   accepts unchanged-module coverage debt beside the supplied fact `coverageOnlyFailure` when there is no plan-caused
   diagnostic, no plan-caused coverage failure and no error-severity baseline diagnostic; an error-severity test-count
   summary on the baseline still withholds the row. `fromVerdict` gives such a row the proof source
   `BASELINE_DEBT_ONLY` with the fingerprints and digest of the debt alone. Failing at the base
   (`pm-runtime/maven-2026-12-23-092309.log`): `BaselineRedRowTest.baselineWarningBesideDebtExplainsTheRed` ("debt
   beside a base warning explains the red ==> expected: <true> but was: <false>"),
   `ChangeLedgerRowStepTest.baselineWarningBesideDebtStampsDebtOnlyRow` ("the row is a baseline_red row ==> expected:
   <BASELINE_RED> but was: <BUILD>"), `...WithoutTheFactRecordsFailedRow` ("the report names the missing only-failure
   fact"). The pinned `baselineWarningBesideDebtExplainsNoRed` is replaced by its opposite. **Pin tests** (pass at the
   base): `errorSummaryOnBaselineBesideDebtWithholdsRow`, `planCausedWarningBesideDebtExplainsNoRed`,
   `planCausedCoverageFailureBesideDebtExplainsNoRed`, `errorBaselineBesideWarningKeepsProofAndFingerprints` (both
   test classes), `planCausedWarningBesideDebtRecordsFailedRow`, `errorSummaryOnBaseBesideDebtRecordsFailedRow`.
   Documents: Javadoc of `BaselineRedRow`, both developer guides, ADR `core-build/024` (amendment of 2026-12-23), item
   4 (_Verdict_) of `doc/specification/job-runtime/03-parsers-and-gates.adoc`.
2. **A second `baseline_red` row is written when it accepts failures the latest row does not** (`0fb2dc3f1`).
   `ChangeLedgerRowStep.stampRed` compares the fingerprints of the row `BaselineRedRow.fromVerdict` builds with those
   of the latest row of the same kind, tree and modules. Failing at the base:
   `otherFailuresOnTheSameTreeAppendSecondRow` ("two baseline_red rows are recorded ==> expected: <[BASELINE_RED,
   BASELINE_RED]> but was: <[BASELINE_RED]>"), `debtOnlyRedAfterDiagnosticRedAppendsItsRow` ("the debt-only red
   appends its row ==> expected: <2> but was: <1>"). **Pin tests**: `subsetOfTheLatestRowAppendsNothing`, the existing
   `baselineRedAlreadyStampedIsSuppressed` and `concurrentSettlementsStampOnce`. Documents: ADR `runtime-job/033`
   (amendment) and `runtime-job.adoc`, both with the consequence for `FreshnessGate` (it reads the latest row alone).
3. **A failed settlement step keeps and logs its cause** (`bbd3b9052`). `recordRowAfterFailure` attaches the fault of
   the recovery append to the first failure as a suppressed exception, unless it is that failure itself; the outcome
   stays `Outcome.Failed`. `SubprocessJobRunner.settleRecord` passes the cause as the exception of
   `JOB_SETTLEMENT_STEP_FAILED` (PM_RUNTIME-207; template, identifier and level unchanged). Failing at the base:
   `recoveryAppendFaultIsSuppressedOnTheFirstFailure` ("the recovery fault is suppressed on the cause ==> expected:
   <[java.lang.IllegalStateException: ...]> but was: <[]>"),
   `SubprocessJobRunnerTest.failedStepWithCauseIsLoggedWithTheThrowable` ("No log message found with level=ERROR and
   message containing=PM_RUNTIME-207 and throwable=..."). **Pin tests**: `sameFaultTwiceIsNotSuppressedOnItself`
   (passes at the base because the base never calls `addSuppressed`; it fails against the fix without its guard with
   `IllegalArgumentException: Self-suppression not permitted`, `pm-runtime/maven-2026-12-23-093258.log`),
   `failedStepReportedAsValueIsLoggedWithoutThrowable`. ADR `doc/adr/035`: the line numbers of
   `ChangeLedgerRowStep.java` (310, 324, 340, 372, 554, 687) and `SubprocessJobRunner.java:2791` are corrected and the
   `recordRowAfterFailure` row says how the second fault is kept; `CatchAuditAdrTest` green.

Traceability: the entry of PLAN-AR-29 is in `doc/Traceability.adoc` under PM-EXEC-6, beside PLAN-AR-28's
(`15c9b6e8a`). Further commits: `8a3ae7b28` (findings of the self-review), `04c91f950` (a local variable for the row
spec), `8db55e0af` (two review findings), `26afae85e` (one review finding: unnamed lambda parameters in the
failed-step logging test), and five merges of `origin/main`: `25178e7d6` (`c119284e7`), `df4255136` (`f730282ae`),
`c404576de` (`e763c0d37`), `36c897b66` (`487cea98f`), `be687f2ec` (`2b9e6304f`). The merged head is `be687f2ec`.

## Hypotheses

- **Refuted:** "`CuiLogger.error` accepts a null throwable". `CuiLogger.error(Throwable, LogRecord, Object...)`
  (cui-java-tools 2.7.0, `CuiLogger.java:703`) declares the throwable non-null in a `@NullMarked` package. So
  `logFailedStep` makes two calls, one with and one without the exception, as the spec says for a refutation.
- **Premise corrected:** `BarrierEvaluator` is in `pm-workflow`
  (`pm-workflow/src/main/java/de/planmarshall/workflow/finalize/BarrierEvaluator.java:385-397`), not in `pm-runtime`.
  Not changed, as the spec asks.
- The other OBSERVED claims of the spec were confirmed at `b8ee2c904` (`BaselineRedRow.java:174-178, 204`,
  `ChangeLedgerRowStep.java:363-366, 529-531`, `FreshnessGate.java:196-197, 268-277`,
  `SubprocessJobRunner.java:2513-2515`).

## Findings

sonar_open_issues: 0 at the merged head (`read_open_issues`: `count_status: confirmed`, analysis revision = head);
quality gate OK, 96.3 % coverage on new code, no hotspot.

a. **The `proof_source` description of the schema states the old rule (owed).**
   `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json:183` still says "a readable
   base with no baseline diagnostic"; the producer now asks for no error-severity baseline diagnostic. The spec rules
   out a change to the schema file, and the file is pinned by hash in `ConfigFileKindPinTest`. ADR `core-build/024`
   names the description as the one statement of the old rule that is left and says its rewording is owed. The
   description adds no validation rule. CodeRabbit raised it (review body) and accepted the answer.
b. **The "no secret reaches the log" claim of deliverable 3 rests on a contract for the assembly's ports.** In this
   repository the exceptions that can arrive as the throwable of PM_RUNTIME-207 are `UncheckedIOException` /
   `IOException` (paths, OS error text), `IllegalStateException`, `InternalFaultException`, `StoreRefusal`,
   `IllegalArgumentException` / `SymbolicLinkRefusal`, `ArithmeticException` and `NullPointerException`; none carries
   a secret (listed in the pull request). The `GateInputs` adapter, the injected settlement steps and the timing
   probes are the assembly's (`plan-marshall-mcp`) and cannot be read here: for them the claim rests on the contract
   now stated in the Javadoc of `GateInputs` and in `runtime-job.adoc` (a fault is logged with its cause chain and
   must carry no secret). Worth a check in the assembly.
c. **Whether a debt-only row covers a check in the pre-merge barrier depends on the assembly.**
   `BarrierEvaluator.coveredByBaseline` needs every `failureFingerprints` entry of a check covered by the rows. A
   debt-only row accepts the debt fingerprints alone; if the assembly files the fingerprints of baseline warnings for
   such a check, the row does not cover it. Not changed here (`BarrierEvaluator` is outside the plan).
d. **Four tests fail on `main` on macOS** (finding e of the landing of PLAN-AR-28, unchanged): `UnitPlacementTest`
   (three tests, `pm-workflow`; `/var/folders/...` expected, `/private/var/folders/...` actual) and
   `EpicWorktreeTest.deletedWorktreeRecreated` (`pm-provider-git`, `ALREADY_EXISTS`). Not fixed here.
e. **Five tests fail under machine load only**, none in a file this plan touches: `LspClientTest.timeout`
   (`pm-runtime`, a 5 s start of the fixture language server; load about 25),
   `DiagnosticCollectorRedactionTest.hostileUrlFloodThroughTheStoredSeam` (120 s bound),
   `AsciidocFormatterTest.manyActiveRowspansAreLinear` and `.mixedExpiryRowspansAreBounded` (2 s bound) and
   `ArchitectureQueriesImpactDriftTest.answersLargeListingWithinTimeBound` (3 s bound), all `pm-core` but the first,
   at load averages up to about 200 from builds of other sessions. Each passed in another run at the same head and on
   CI. Two full pre-commit runs ended on them; the five runs after that carried
   `-Dsurefire.rerunFailingTestsCount=2`, and one of those (at `26afae85e`) needed it for two of these tests.
f. **Text-only changes outside the Expected Surface** (surface delta): the Javadoc of
   `ChangeLedgerRecord.ProofSource.BASELINE_DEBT_ONLY`, the Javadoc of `JOB_SETTLEMENT_STEP_FAILED` in
   `RuntimeLogMessages`, and one parenthesis each in ADR `core-build/017` and `core-build/022`. Each stated the old
   rule; the self-review found them. No behaviour changes there.
g. **`verify -Ppre-commit` rewrote no file this plan does not touch** in the six complete runs of this plan, the one
   at the merged head included (after the merge that brought `ShortLandingTest`); the rewrites the spec names did not
   appear. The first run re-indented one expression of `ChangeLedgerRowStep.baselineRedRow`, which `04c91f950`
   replaces by a local variable; the five runs after it rewrote nothing.
h. **Sourcery refused the review** (monthly quota of the organisation used up). It is optional.
i. **One CI leg was cancelled once** at `8db55e0af`: `build / build (27)` hit its 45-minute limit after silent pauses
   of 452 s, 1582 s, 229 s and 193 s at module starts, with no test running; the Java 25 leg of the same run passed in
   12 minutes. Re-run once (`ci checks rerun`), green.
j. **One review-body finding was read late.** CodeRabbit's review of `df4255136` (15:35Z, repeated at `c404576de`,
   16:54Z) carried one minor finding in its body: unused named parameters in three callbacks of
   `SubprocessJobRunnerTest` (`FailedStepLogging.settledWith`). The run had read the reviewer's status comment alone
   and reported "no new review"; the review records were read about 90 minutes later. Fixed in `26afae85e` (unnamed
   parameters; the lambdas this pull request adds were searched, this was the only place), answered in a comment on
   the pull request. `review-gate` parsed `review_body_findings_total: 0`; the own count is 3 (the schema description,
   the traceability wording, the unnamed parameters), all handled.
k. **`main` moved five times in product sources while the gate builds ran** (`c119284e7` workflow versions and the
   skill; `f730282ae` PLAN-KIT-07 and the change map; `e763c0d37` PLAN-CL-77; `487cea98f` PLAN-CL-48; `2b9e6304f`
   PLAN-CL-66). One round of the local builds takes 85 to 110 minutes on this machine, longer than the distance
   between two merges of that day: three running rounds were stopped as obsolete, and the complete round at
   `36c897b66` ended with `main` already moved. Each move was merged (clean every time; shared files
   `doc/Traceability.adoc`, once `RuntimeLogMessages.java`, once `ChangeLedgerRecord.java`) and the builds were run
   again. The first round that ended with `main` unmoved was the one at `be687f2ec`. Cost: the pull request was
   opened at 11:01Z and merged at 21:42Z; the last change of this plan's own code was `8db55e0af` (11:12Z) and of its
   tests `26afae85e` (17:00Z).
l. **The merge queue dropped the pull request once, for a flaky test of `main`.** Merge-group run 51439255786:
   `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile:352` (`pm-runtime`, package `speech`, not touched here)
   failed with "the wait was interrupted ==> Unexpected null value" after 0.035 s; the test thread ended without a
   result when the interrupt arrived. The same test failed on `main` (push run 51236080131 at `341eb5d7a`,
   2026-12-23T03:16Z) and in the queue run of #1185 (51231477722), before this pull request existed. The same tree
   had passed it in both legs of the pull request and in three local runs. Entered again unchanged; the second queue
   run was green. Not fixed here (outside the spec).
m. **CodeRabbit was rate limited once** (17:02Z at `26afae85e`, visible only in its check run: "Review rate limited";
   its plan includes one review per hour). It reviewed `c404576de..36c897b66` (which holds `26afae85e`) at 18:24Z and
   `36c897b66..be687f2ec` at 19:51Z on its own, both with no actionable comment. One trigger comment was posted in the
   whole run (12:40Z).

## Decisions taken without asking

- Full builds run with `-fae`, and the local gate is "no failure but the four macOS ones of finding d" (as PLAN-AR-28
  did); the checks of the pull request on Linux are the green evidence for `pm-workflow` and `pm-provider-git`.
- The schema description is not changed (finding a); the spec's constraint was read as covering the file.
- The run did not stop for the limit of finding b; it is named in the pull request.
- The commits carry no `Co-Authored-By` trailer and the pull request body no attribution line: an instruction of the
  session forbade attribution lines, also where `CLAUDE.md` asks for the trailer.
- `origin/main` was merged into the branch five times (finding k). After the first merge (`25178e7d6`), which
  brought no source, test or document of the product, `verify -Pcoverage` and the integration-test builds were not
  repeated. After each of the four that brought product sources the round was started again; the rounds at
  `36c897b66` and at `be687f2ec` ran to the end. At the merged head `be687f2ec`: `verify -Ppre-commit -fae` 24,357
  passed, 188 skipped, the four macOS failures, no flake, no rewrite (`default/maven-2026-12-23-194532.log`);
  `verify -Pcoverage -pl pm-runtime -am` green with 15,701 tests and the coverage checks of `pm-core` and
  `pm-runtime` met (`pm-runtime/maven-2026-12-23-203809.log`); `verify -Pintegration-tests` green for `pm-core`
  (21 tests) and `pm-runtime` (56 tests); checks, Sonar read and review gate read again there.
- `verify -Pcoverage` is green as `-pl pm-runtime -am` (the two modules with changed code); the one full `-fae`
  coverage run (at `04c91f950`) met the checks of `pm-core` and the providers and stopped in `pm-runtime` at the load
  failure of finding e.
- The full builds were started in the background with an explicit `--timeout` (7200 s for pre-commit, 3600 s for the
  others) and, from the third run on, with `-Dsurefire.rerunFailingTestsCount=2` (finding e): the learned bound and
  the time-bound tests did not hold on a machine other sessions loaded. A test that fails on all three tries still
  fails the build; the logs were read for `Flakes`.
- The pull request was entered into the merge queue a second time without a change, after the cause of the drop was
  found outside the change (finding l).
- The fix of finding j was limited to the lambdas this pull request adds; callbacks of the same file that were there
  before keep their named parameters.
- Commits no reviewer saw: none. CodeRabbit reviewed `04c91f950`; `04c91f950..8db55e0af` after one trigger comment;
  `8db55e0af..25178e7d6`, `..df4255136`, `..c404576de`, `c404576de..36c897b66` and `36c897b66..be687f2ec` on its own.
  Its last review of a code commit is the one that covers `26afae85e`; the last two reported no actionable comment.

## Questions asked

None that stopped the run. Two points were put to the operator in status messages, neither answered, neither needed
to proceed: whether the schema description should be reworded in this pull request (finding a; not done), and
whether, after a further move of `main`, the local pre-commit and coverage builds may be left out (finding k; the
rule was followed as written, every round was run).

## Residue

- Finding a: reword the `proof_source` description of `change-ledger-record.schema.json` and update the hash pin.
- Findings b and c: two checks in the assembly `plan-marshall-mcp`.
- Findings d and e: the macOS failures and the five load-bound tests.
- Finding l: `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` fails now and then on CI (three runs of
  2026-12-23, two of them without this change); the test interrupts the transcription thread as soon as the stderr
  file exists, and that thread then ends without a result.
- Runbook: gate 6 has no bound for a `main` that moves faster than one round of the local builds (finding k); the
  status comment of a reviewer does not show a finding in a review body (finding j); the learned build bound and the
  tests with a time bound of their own under machine load; the Sonar read while the branch is ahead of `origin`; a
  denied `sysctl`. The list was given to the operator at the end of the run.
