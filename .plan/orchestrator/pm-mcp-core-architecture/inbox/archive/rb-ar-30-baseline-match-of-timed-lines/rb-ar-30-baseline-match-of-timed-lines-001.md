envelope_version=1
sender_type=plan
sender_id=rb-ar-30-baseline-match-of-timed-lines
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-24T15:54:40Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-30-baseline-match-of-timed-lines
epic=pm-mcp-core-architecture
pr=#1219
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2304
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: s6, R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24. Read completely at
setup in revision s6 (2026-12-22). R12 not triggered: no log record added (PM_RUNTIME-207 keeps template, identifier
and level).

Executor and lane: executor 0.1.2304, lane 0.1.2312 (`executor-skew` answered `skew`; the versions differ in the last
number by 8, so the run continued, as the owner decided on 2026-12-22).

Merge commit: `1e5cc97efa3234ca6ae3646113b95d40ed8893ee` (PR #1219, through the merge queue, first entry). Branch
`fix/ar-30-baseline-match-of-timed-lines` deleted locally and remotely, worktree removed without force, `main` pulled.
One pull request; no documentation pull request was needed (no requirement, `cross-cutting.adoc` or shared
specification changed). The call named no effort.

The pull request body is the surviving record of the evidence (the failing assertion messages at the base, the pin
tests, the tests written with the implementation). Log names below are files under
`.plan/local/plans/NO_PLAN/build-results/` of the main checkout.

## Deliverables

All four are built. None is reported as not built.

1. **The same failure matches although run time and test counts differ** (`f9cc23994`, review fixes `fc6e3b5ee`,
   `ccab835c3`). `BuildToolLines.withoutRunTime` is the one place of the closed forms; `FailureFingerprint.of` applies
   it for class `build` without a file. `TestCountSummaries.counts` and `BaselineVerdictEngine` match a Maven or Gradle
   summary by shape and failing count. Failing at the base `459a49685` with the production code unchanged: 15 of 107
   tests (run of 2026-12-24 09:47); the messages are in the pull request body. (e): no file below `src/test/resources`
   is in the diff. (g): the other parser families (pytest, Jest, TAP, ESLint, TypeScript, npm errors) file no run time
   and no test count; `BuildToolLinesTest.OtherFamilies` holds it.
2. **A line that only says the build failed explains no red** (`00096a130`, `fc6e3b5ee`, `ccab835c3`, `84e0bd68d`,
   `328e09120`). `BuildToolLines.isGenericResult`, `BaselineRedRow.explainedByBaselineError`;
   `ChangeLedgerRowStep.unattributedFailingTests` counts failing tests through `BuildToolLines.failingTests`. (e): the
   same hole exists for Maven's `Failed to execute goal <goal> on project …`, which is in the closed list;
   `Failed to execute goal on project …` (no goal ran) is not.
3. **Documents** (`a20cb11cb`, and each later fix with its rule): item 4 _Verdict_ of
   `doc/specification/job-runtime/03-parsers-and-gates.adoc`, `pm-core/doc/developer/core-build.adoc`, ADRs
   `core-build/016` and `/017` amended in place (2026-12-24), Javadoc of `FailureFingerprint`; `proof_source` of
   `change-ledger-record.schema.json` with its pin in `ConfigFileKindPinTest`, no format version changed; ADR
   `core-build/024` no longer names the rewording as owed; `pm-runtime/doc/developer/runtime-job.adoc` on recovery.
4. **PM_RUNTIME-207** (`ce21341c9`): the Javadoc of `RuntimeLogMessages.JOB_SETTLEMENT_STEP_FAILED`. The regenerated
   `doc/log-messages/pm-runtime.adoc` is unchanged; `runtime-job.adoc` and ADR `runtime-job/006` do not make the false
   statement and are unchanged for it.

`doc/Traceability.adoc` has the plan's entry (`a03003e5e`). Style rewrites of the gate: `930f902d9`, `a4e6b59c8`;
branch tests: `478dbed3b`.

Builds at the final head `328e09120` (macOS, gate builds with `-fae`): `verify -Ppre-commit` 25 236 passed, 4 failed
(the four tests the spec names as failing on `main` on macOS), 188 skipped, no rewrite
(`default/maven-2026-12-24-141556.log`); `verify -Pcoverage` the same counts, every changed line and branch of the main
sources covered (`default/maven-2026-12-24-150542.log`); integration tests `pm-core` 21 green
(`pm-core/maven-2026-12-24-145911.log`), `pm-runtime` 56 green (`pm-runtime/maven-2026-12-24-150129.log`). CI at the
head: both build legs, integration tests and Sonar green.

## Hypotheses

- "The other parser families file no run time and no count": CONFIRMED over every expected `diagnostic` line of
  pyproject, npm-jest, npm-tap, npm-eslint, npm-typescript and npm-errors below `ported/build`.
- "A Gradle task whose findings the parser does not recognise leaves only the generic lines": CONFIRMED with a run of
  Gradle 9.8.1 (stand-in task `styleCheck`). That version words the line
  `Execution failed for task ':styleCheck' (registered in build file 'build.gradle').`
- Premises read at `459a49685`, all CONFIRMED: `FailureFingerprint.normalize` (:152-154) normalises NFC and whitespace
  only; `ChangeLedgerRowStep.evaluateVerdict` (:734-748) filters nothing; `BaselineRedRow.fromVerdict` (:208-223) is
  empty when `planCaused` is not; `unattributedFailingTests` (:750-759) counts lines; `FailureGathering.fromBuild`
  (:154-159) fingerprints the prepared message; the three pinned digests of `baseline-verdict-cases.json` hold no timed
  form; `start/JobRecoveryStep.java:333-342` reports the whole outcome of the failed step.

## Findings

- `sonar_open_issues`: 0 at the head `328e09120` (issues and hotspots, `count_status: confirmed`), quality gate OK, new
  coverage 100.0. The first analysis (of `478dbed3b`) listed 2: `java:S2692` (`indexOf(...) > 0`) and `java:S1192` (the
  literal `failed`); both fixed in `ccab835c3`.
- CodeRabbit reviewed twice (`478dbed3b`, on its own when the pull request opened; `84e0bd68d`, on the trigger). Five
  threads: four fixed (two tests of one Jest line counted as one; an assertion text ending like a timed test line lost
  its run time; summaries of two classes undercounted; a chained Maven location counted twice), one answered and not
  built (Residue 1). Four findings in the review bodies: one done (failure classes from the enum), three answered with
  reasons (Residue 1 and 2; the specification keeps its closed lists). `review-gate` parsed 0 of the 4 body findings:
  `review_body_findings_total` above is my own count, and the comments on the pull request are their record.
- The fresh reviewer agent of gate 2 found, before the pull request, that located lines were counted per line and not
  per test; fixed in `fc6e3b5ee` and seen failing with the fix disabled.
- An erroring Maven test (`<<< ERROR!`) is filed `UNRECOGNIZED`, not `TEST_FAILURE`; `BuildToolLines.isFailingTest`
  therefore reads no category.
- TAP files two lines per failing test, one located and one without a file.
- Sourcery did not review: the month's free allowance of the account was used up.

## Decisions taken without asking

- The run-time rule applies to class `build` without a file only, on the normalised message; a line that does not fit
  a closed form entirely keeps its run time.
- Maven and Gradle summaries match by shape and failing count; Jest and pytest file no summary and keep the fingerprint.
- The generic list: Gradle's `FAILURE: Build failed with an exception.`, `Execution failed for task '`, `BUILD FAILED`
  (bare or timed), Maven's `Failed to execute goal <goal> …`. The section headers `Failures:`, `Errors:`,
  `COMPILATION ERROR :` were examined and not added.
- An error-severity generic result line on the baseline still withholds a debt-only row (`explainedByDebt` unchanged,
  pinned by `genericResultLineBesideDebtWithholdsRow`); see Residue 3.
- A located test failure is keyed by file and line where its message holds that line as a whole number, else by file,
  line and message. Where the parser measured no count, the failing tests of the run are the sum of what its summaries
  state; this costs a failed `build` row for a cut log that keeps the class line and the totals of one execution.
- A test failure without a file that names no test in a closed form (a TAP `not ok` without a location) proves no
  failing test: fail closed.
- The catch lines ADR `doc/adr/035` cites for `ChangeLedgerRowStep.java` were re-derived (312, 326, 342, 374, 556,
  699).
- Gradle's `Nm Ns` and `Nh Nm Ns` durations are written from Gradle's formatter, not observed in a run.
- Commits and the pull request body carry no attribution trailer: the session's instruction forbids attribution lines
  and says it overrides `CLAUDE.md`, whose _Git Workflow_ asks for `Co-Authored-By: plan-marshall`. I followed the
  session's instruction and did not choose between two standing texts of the repository.
- The gate builds ran with `-fae` and an explicit `--timeout`: without `-fae` the reactor stops at `pm-workflow` on the
  three `UnitPlacementTest` failures and builds no later module.
- The pull request was opened before the integration tests had run locally; CI ran them green, and both ran locally at
  the final head.
- Commit no reviewer saw: `328e09120` (the chained location and one sentence in four documents and one Javadoc).
  CodeRabbit is `review_complete_after_handling`, its last review is of `84e0bd68d`, and its allowance is one review
  per hour.
- To see a review fix's test fail, the fixed sources were put back to the previous commit for one run each, noted in
  the progress file and restored before any commit.

## Questions asked

None.

## Residue

1. **The parser hands the settlement no execution scope and no count for an unmeasured run** (CodeRabbit, thread on
   `ChangeLedgerRowStep.java` and the architecture finding of its second review; not built). Two effects: the collector
   files a diagnostic once per category, file, line and the first 100 characters of its message, so of two class
   summaries with equal counts, equal run time and a long common package prefix the step sees one and
   `TestCountSummaries.statedFailing` undercounts; and a cut log that keeps the class line and the totals of one
   execution is counted twice and gets a failed `build` row. Both need a change of what the parsers file or of
   `TestCounts` (ADRs `core-build/002` and `/013`), which the spec kept fixed. A plan of its own.
2. **A cause the parser does not file** (CodeRabbit, architecture finding of its first review; not built): a red with a
   located baseline error keeps its row as D2(c) decides; a second, new cause of a Gradle task the parser files nothing
   for leaves no evidence on either side.
3. **A generic result line beside coverage debt**: where the build tool itself enforces the coverage threshold, both
   sides hold a generic result line, so that red gets a failed `build` row even with `coverageOnlyFailure` supplied.
   ADR `core-build/017` records it as not decided. A question for the epic: should a generic result line be ignored by
   `explainedByDebt` too?
4. Two reactor modules with textually equal totals are one base summary, and a summary's shape carries no module.
5. The located lines of an erroring Maven test are `UNRECOGNIZED`; the line that names the test proves it.
6. The four tests that fail on `main` on macOS (`UnitPlacementTest` ×3, `EpicWorktreeTest.deletedWorktreeRecreated`)
   make every local gate build red; only CI shows a green reactor.
7. What the runbook missed: a gate build under the load of other sessions ran past an explicit bound of 2400 s (2584 s
   on the rerun); the review gate parses none of CodeRabbit's body findings of the "Architecture Findings" form; the
   reviewer's reply in a thread is listed as a review, so "a review after the head" cannot be read from the times of
   `ci pr reviews` alone.
