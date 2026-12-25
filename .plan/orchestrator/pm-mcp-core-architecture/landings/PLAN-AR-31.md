# Landing Analysis: PLAN-AR-31 — A base failure explains a red only where the log names what failed, and four checks stop dropping what they cannot read

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1230 (merge `fba056c533a15ff93aac58cc20efe0c65c985638`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-25 from the inbox message `rb-ar-31-evidence-of-a-baseline-red-and-honest-discovery-001.md` (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1230 is `merged` at `fba056c53`, parent `b862ef79d`; 49 files, +2319/-506; all required checks green. The run reports `deliverables_done=5` of 5, and the reading agrees for every lettered condition.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A base failure explains a red only where it names what failed | shipped | `BuildToolLines.namesWhatFailed`, `ParsedBuild.everyFailureFiled`, `GradleFailureEvidence`, `ChangeLedgerRowStep.failedRowOfUnexplainedRed` |
| D2 A filtered run is not stamped fresh, a dimension that did not run is named | shipped | `ChangeLedgerRowStep.leftOutTests`, `GateInput.selection`, `GateFacts.notAttempted` |
| D3 An unread dependency tree is an unreported module | shipped, for the default tree characters (L3-4) | `MavenDiscoveryOutputParser`, `GradleDiscoveryOutputParser`, `DiscoveryJobOutput`, `DiscoveryJobFacts` |
| D4 The key covers the build logic | shipped | `DiscoveryJobKey.isGradleDescriptor`, `NamedBySettings` |
| D5 Documents and one unused method | shipped; one new sentence is false (L3-3) | ADRs `core-build/016`, `017`, `024`, `core-build.adoc`, `ModuleDiscoverySnapshot` |

Files outside the declared surface, each explained in the message: `03-module-discovery.adoc`, `core-buildsystem.adoc`, `DiagnosticCollector`, `TestCountSummaries` (Javadoc), `GradleFailureEvidence` with its test, `GateCoverageTest`, `MavenOutputParserTest`, `TestCountSummariesTest`.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data.

- **Dispatch:** one read-only leaf per landing — reason: 30 lettered conditions over 49 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 one contradiction of the orchestrator's spec; layer 2 no condition missed; layer 3 2 majors (both fail closed, both the consequence of the spec), 2 false claims, 3 minors. No blocker.
- **Re-read by the orchestrator:** all changed production code, the specification, the developer guides and the ADRs; for L3-1 the constructor or builder of every parser; for L3-2 the goal lines of recorded builds of this repository. L3-1 was graded by the orchestrator, L3-2 found by the leaf.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | 1(b) widens the rule for the forms of the npm and Python tools, while 1(c) leaves the new member `false` for every parser that does not set it, and the spec makes no other parser set it | checked (leaf, orchestrator) | refutes the spec's consistency | a defect of the orchestrator's spec; L3-1 is its consequence. The list of rows knowingly given up in the Standing Constraints names neither L3-1 nor L3-2 |
| L1-2 | 1(g) "the Maven parser files every `[ERROR]` line" | refuted by the run in one case, handled | refutes | landing message, section 3; L3-2 shows how common the case is |
| L1-3 | `quality-gate` is not among the five test gates | checked | confirms the spec | the verb set defines it as static checks, formatting and lint (`02-confinement-and-environment.adoc:357`), so its row claims no tests |
| L1-4 | both hypotheses of the spec | confirmed by the run with Gradle 9.8.1 and Maven 3.9.16 | confirms | landing message |

**Layer 1 verdict:** findings — 1 contradiction.

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | info | the pull request says the control of 1(f) runs with `gradle-failure-real.log` on both sides; the step test uses a literal rebuilt from it, `GradleFailureEvidenceTest` reads the file | `ChangeLedgerRowStepTest.recordedGradleCompileFailureIsBaselineRed` |

**Layer 2 verdict:** clean but for one info. That the tests fail at the base is read, not run.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `EslintOutputParser`, `TypeScriptOutputParser`, `JestOutputParser`, `TapOutputParser`, `NpmErrorParser`, `PyprojectOutputParser` (none sets `everyFailureFiled`), `ChangeLedgerRowStep.java:682` | any red of an npm or Python project whose failures all stand on the base | never a `baseline_red` row, always a failed `build` row: the baseline separation does not work for two of the four build systems. At the parent the row was written | **major**, fails closed |
| L3-2 | `DiagnosticCollector.collectAll`, `MavenOutputParser.java:294` | `verify --fail-at-end` where two modules have failing tests, all of them old | both goal lines are equal in their first 100 characters, up to `(default-test) on p`; the second is dropped as another failure, the member is `false`, and no `baseline_red` row is written. Seen in recorded builds of this repository (`pm-workflow` and `pm-provider-git`, the known macOS failures). At the parent the row was written | **major**, fails closed |
| L3-3 | `BuildToolLines.java:175-176`, `core-build.adoc:1076-1078` | the plan repairs one old failing test and breaks another whose lines are not filed | "raises the failing count of the summary above the base's" is not true, the count stays equal. What protects is `everyFailureFiled`, not the count; no wrong row was found | false claim |
| L3-4 | `MavenDiscoveryOutputParser` (`looksLikeBranch`), `core-discovery.adoc:239`, ADR `core-discovery/006:53` | a project that sets the `tokens` parameter of `dependency:tree` to `extended` or `whitespace` | no line is read as a branch, and the module is reported without dependencies; "a line inside a tree that is no branch costs no dependency" is then false. The same at the parent; reasoned, not run | false claim, with a rare input |
| L3-5 | `BuildToolLines.isFailingTest` | a Maven or Gradle test failure without a file whose text holds ` › ` | counts as a line that names a test | minor, no wrong row found |
| L3-6 | `DiscoveryJobKey` | a change of `gradle.lockfile` or of a wrapper's properties file alone | the recorded output is reused; versions may be old, the edges between modules are not affected | minor |

**Layer 3 verdict:** findings — 2 majors, 2 false claims, 2 minors. The step is not live before the assembly supplies its `GateInputs` adapter, so no row was ever lost. L3-1 and L3-2 are graded major for the same reason as PLAN-AR-29 L3-1: a failure of the base is blamed on the plan.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word of 2026-12-21 covers it.
- Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed: true`. The run counts 7 body findings and handled each; the gate's parser does not count them.
- Sonar: the check of the pull request is green; the run's count of 0 open findings is **not re-verified**.
- The commit no reviewer saw, `65d5a47fe`, changes two sentences; the run says so.
- The merge queue dropped the pull request once for the flaky `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile`; the second entry merged. #1229 has since changed that area.

## Residue of the run, dispositioned

- `quality-gate` is not asked for its test selection: right as it is (L1-3).
- npm and Python gates never get the row: L3-1, staged.
- The worker crash after the count line, the parts of an included build outside the key, a test of the same name in another module, and the plugins and source sets of an unreported Gradle project: stated limits, entered in `closing-register.md`.
- Eight test classes above 400 lines: style, not taken.
- Runbook notes (known macOS failures, parallel builds): the runner's, no work of this epic.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1230, `landing` and `plan_marshall_plan_id` stamped
- [x] L3-1 to L3-4 staged in PLAN-AR-32 (R22: no staged plan existed)
- [x] `closing-register.md`: the points PLAN-AR-31 carried are marked landed; L3-5, L3-6 and the residue entered
- [x] `queue-view.md` regenerated, message, row and spec archived; the charter WS-06 stays for PLAN-AR-32
