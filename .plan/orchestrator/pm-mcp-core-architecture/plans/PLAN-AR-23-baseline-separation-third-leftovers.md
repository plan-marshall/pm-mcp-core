# PLAN-AR-23: Baseline separation, third round: the fail-closed contract restored, the worktree port enforced, the module directories derived, the settlement report consumed and the pins made real

epic: pm-mcp-core-architecture
workstream: WS-03-build-gates-and-settlement
lane: runbook
package: build-parsers-and-gate-honesty (closed by PLAN-AR-11 and annotated by PLAN-AR-19; this plan reopens nothing and touches no package row of `doc/plans/README.adoc` beyond correcting the wording PLAN-AR-19 left)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-23-baseline-separation-third-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** PLAN-AR-19 listed tests as failing at a head that its own landing record shows pass at the base (the `modules` pins, the README/docs join, the module-scope control); a clause whose test cannot fail at the base says so in the pull request and does not claim a failing run id.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` and `pm-runtime/doc/developer/runtime-job.adoc` (both exist, extended); ADR directories `pm-core/doc/adr/core-build/`, `pm-core/doc/adr/core-store/` and `pm-runtime/doc/adr/runtime-job/` (next free number of each at outline time, R11; ADR core-build/017 and 022, and runtime-job/033 are extended or superseded where they hold the decision, never rewritten in place without saying so).
- R12: a log record where deliverable 4 logs a skipped step; it takes the next free `PM_RUNTIME` identifier of its level and is documented in `doc/LogMessages.adoc`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`, `cui-logging` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-19 (`f3d600dccf532652c9240008149d0c73230e76ae`, #1080); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-19 (`landings/PLAN-AR-19.md`) found: a fail-closed baseline verdict that now reports coverage debt without base evidence, against its documented and tested contract; a `baseline_red` row that any non-empty debt explains; a worktree port whose exact-plan-id rule nobody applies; module directories that still record a module outside the footprint; a settlement report nobody reads and a red row that an earlier failure still loses; and links, tests and pins that claim more than they check.

## Provenance

- `landings/PLAN-AR-19.md` of this epic (the drain of 2026-12-19, PR #1080, merge `f3d600dcc`), three-layer analysis by two read-only leaves; the points marked in the landing as re-read were re-read by the orchestrator at the merge commit. Points this plan does not take stay in that record.
- Staged by the orchestrator under standing rule R22 point 3 (revision s3): no staged plan holds `core.build`, the change-ledger code of `core.store` or the settlement of `runtime.job` (PLAN-AR-22 touches `BuildLogParsers`, `JobRecord` and `ArgumentCheck` for the catalogue records only), so one specialised leftover plan; none asked. Five deliverables, the cap of a plan staged from scratch.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, says in the progress note what it found, and captures its failing run at the head where it claims a defect.

1. **A fail-closed baseline verdict reports no debt, and a `baseline_red` row needs an explanation that is an error (tests first, R10; PLAN-AR-19 landing L1-2, L1-3, L3-1, L3-2).**
   - Done when: (a) re-read at the head first: `BaselineVerdictEngine.evaluate` (`BaselineVerdictEngine.java:105-118`) answers `baselineDebt(input.coverageFailures())` when the base run or result could not be obtained, where the base returned `List.of()` and ADR core-build/017 decided 'the fail-closed verdict reports no debt'; PLAN-AR-19 reversed that with no operator decision and its spec's 'inherited design' was false. The contract is restored (the orchestrator's decision, confidence 75, reversible by the operator before this plan is emitted): with no base evidence every coverage failure is plan-caused and no debt is reported, a test that fails at the head for an unobtainable base with a coverage failure in an unchanged module and a matched control that a readable base still reports debt; the stale text that still states the contract is made true or deleted together (`BaselineVerdict.java:24-30,38`, `BaselineWorktrees.java:35-36,188`, the engine's class Javadoc and its over-long line, ADR core-build/017, `03-parsers-and-gates.adoc`), and the `baseline_debt_only` provenance of `ChangeLedgerRecord` and the schema is kept only for a debt-only red that has base evidence; if the operator reverses the decision before emit, this clause reads: the reversal is documented as an ADR with the reason, the provenance names that no base result was obtained, and the freshness gate does not treat such a row as fresh for the footprint; (b) `BaselineRedRow.explainsRed` (`BaselineRedRow.java:157-166`) returns true for any non-empty `baselineDebt`, and `ChangeLedgerRowStep.java:433` uses it, so a `FAILED` gate whose real error is unparsed, beside any unchanged-module coverage debt (or a baseline warning), stamps a `baseline_red` row: the predicate requires that the red is attributed, an error-severity non-summary baseline diagnostic or a coverage failure that is the gate's only failure (a measured fact, not a parsed-nothing absence), with a test for the unparsed-error-plus-debt case that fails at the head and a matched control for a debt-only red that is the gate's sole failure; (c) the debt-only provenance is one rule: the row rests on the coverage debt and names that, not `ci_base_result` for a red whose proof is a coverage comparison (`debtOnlyRedStampsBaselineRedRow` is titled 'names the proof it rests on' and pins `CI_BASE_RESULT`), the two debt-only cases (fail-closed and readable base) are labelled the same way, and the schema's description of `base_commit` ('the commit whose result proved the failures') is true for each; (d) `stampRed` reports a warnings-only baseline with a reason ('no error-severity baseline diagnostic explains the red') and not 'plan-caused diagnostics: 0 []'; `classifyRun`'s remaining refused fates (CANCELLED, INDETERMINATE, REFUSED, FAILED_UNPARSED) each have a test through `evaluate`. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The baseline worktree port is enforced, not advisory (tests first, R10; PLAN-AR-19 landing L1-4, L3-5, L3-9).**
   - Done when: (a) re-read at the head first: `BaselineWorktreePlan.isTreeOf` (the exact plan id, no prefix match) is never called, and `BaselineWorktrees.decide` (`:144-146`) passes `existing.path()` to removal as the port answered it, so a port that scans by prefix has another plan's tree (`ab-cd` for `ab`) removed: `decide` applies `isTreeOf` to the answered path and refuses a tree that is not this plan's, a test per case with the matched control of the exact tree; (b) the removal path is the observed one: `BaselineWorktreePlan.decide` (`:259-261`) removes the computed path `path(planId, observation.mergeBase())` where the tree at the requested path reports another merge base (or a non-40-hex one, which makes `path()` throw), and the dirty branch (`:264`) ignores `existingPath`, so the dirty old tree at another path is leaked and a clean one is REUSE on a path that does not exist: each branch removes or reuses the path the port observed, a test per branch that fails at the head, and `removeMovedTree` is rewritten to pin the right assumption; (c) `Port.existingTree` (`BaselineWorktrees.java:68`) returns `Optional<ExistingTree>` (repository rule: absence is `Optional`), with `mergeBase` a `@Nullable` component of the record; (d) `RunVerdict` rejects a verdict that is both accepted and refused (an invariant in the constructor) or `evaluate` reads the whole verdict, and `classifyRun` has a production caller or is removed with its rule stated where it is applied; the old `applyOperations` test is retitled for what it exercises and the landing's mis-named test (`dirtyingRunWithholdsFallback`) is the one the guide cites; (e) the new hand-written `BaseResultSource` lambdas of `BaselineWorktreePlanTest` and `BaselineVerdictEngineTest` (`wrongCommit`, `wrongCheck`, the inline `Optional.empty()` sources) are EasyMock mocks or are generated, because the repository rule is 'no new hand-written fake' and ADR 026 is a closed list. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The module directories are derived from the footprint, and the diagnostic paths keep their promises (tests first, R10; PLAN-AR-19 landing L1-9, L3-3, L3-10, L3-12).**
   - Done when: (a) re-read at the head first: `ChangeLedgerRowStep.deriveFacts` (`:309-310`) builds `moduleDirectories` from the footprint's `modulePath` alone and `ChangeLedgerRowStepTest.moduleOutsideFootprintBuildOutputIsSideState` (`:419-431`) asserts that `outside/build/secret.txt` of a module outside the footprint IS recorded, the very behaviour PLAN-AR-19's D3(e) named as the defect; the rule is decided from the specification of `03-parsers-and-gates.adoc` (the build output of any discovered module is side state, or only that of the footprint's modules, with the reason) and the test asserts the decided rule and fails at the head for the other reading; the derivation goes through the build-system record's module-path rule (`BuildSystemRecords`), not a hard-coded directory, with a test per build system that can fail; (b) `FootprintLabels.ModuleInput.gradle(String projectPath)` still sets `modulePath` to the coordinate (`:a:b`) where `fromDiscovery` uses the directory: the factory takes the directory or is removed, a test; (c) `DiagnosticPaths` (`:129`) rewrites a blank message to `.` and bypasses `FailureFingerprint`'s 'see build log' fallback, `rootOf` calls `toAbsolutePath()` so a relative root relies on the JVM working directory though the class says it touches no file system, and the quote-closing scan is quadratic on a pathological message: each is fixed or stated in the guide as accepted with its bound, a test per fix; (d) ADR core-build/015:39 ('last segment of the project path') is brought in line with `GradleOutputParser` (the full project path) and the ported golden fixture change (`pm-provider-http` to `pm-providers:pm-provider-http`) carries the deliberate-change note ADR core-build/002 requires. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The settlement report is consumed, one refused line does not block every green stamp, and the failure paths keep their cause (tests first, R10, R12; PLAN-AR-19 landing L1-5, L1-6, L3-4, L3-6, L3-7, L3-8, L3-9).**
   - Done when: (a) the rule for an earlier failed step is decided (operator question owed, below) and implemented as decided; re-read at the head first: `JobSettlement.settle` skips `CHANGE_LEDGER_ROW` after a failed `METRICS_ROW` or `WORKER_QUEUE_TASK`, so no `gate_facts` and no failed row are written for a red run and a later green rerun leaves an older fresh green row as the latest evidence, against 'no failure loses the red row' of PLAN-AR-19 D4(d); a test that fails at the head for the decided rule, and the guide's 'why' is a reason, not a restatement; (b) `Report.skippedSteps()` has a consumer: `SubprocessJobRunner.settleRecord` logs each skipped step as a `PM_RUNTIME` WARN record (R12, asserted with `LogAsserts`) and `JobRecoveryStep` reads it, or the report member is removed; the skip after a failed `FATE` (which lists even the cleanup steps) has a test; (c) `ChangeLedgerRowStep.snapshot`/`stampPassing` fails every green stamp on any `Refused` line anywhere in the ledger, including a line of another format version, and names only the first: a refusal scoped to the gate, tree and head the step stamps (or all refusals named), a test with an unrelated refused line that fails at the head; (d) the four `catch (RuntimeException)` of the step keep the cause (a `LogRecord` with the exception, or the cause on the `Failed` outcome), and faults in `deriveFacts`, `evaluateVerdict` and `FootprintLabels.evaluate` each have a test through the failure path; the two-thread test covers the red, `baseline_red` and interrupted paths as well as `SUCCEEDED`; (e) the unclaimed-file deny-list of `requiresCoverage` (`isKnownNonSource`) is read from the build map or the routing records, not a second list in the step, with a test for `.sh`, `.kts`, `.gradle`, `.png`, `.gitignore` and `LICENSE`; `TestCountSummaries` applies its family predicates only to the diagnostics of the parser that produced them (a prose message `Tests: ... total ...` from another parser is kept) and matches Jest's `Test Suites: ... total` or states it is out, a test per case. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The link check, the stale names and the test hygiene are what the landing said they were (tests first, R10; PLAN-AR-19 landing L1-1, L1-10, L1-11, L3-11, L3-12 and Layer 2).**
   - Done when: (a) re-read at the head first: the nine links PLAN-AR-19 replaced were GitHub permalinks that resolved, and `AdrLinkTargetsTest` skips every `://` link, so it checks none of the links the spec named; the replacement points at `doc/plans/README.adoc`, the index row, where the permalink reached the package's own task list: the closed package's record is stated once (where the project keeps it) and the ADRs point at it; `AdrLinkTargetsTest` gains a non-vacuity guard (a count of ADR files and links scanned that is at least the known floor, and a matched negative control with a planted broken link in a test resource), takes the repository root from the class's location and not from `..`, and checks `xref:`, `include::` and non-`.adoc` targets as its Javadoc ('file or directory') says; (b) ADRs core-build/001, 002, 003 and 005 (inline code) and `FreshnessGateTest:53` still name the deleted `doc/plans/build-parsers-and-gate-honesty.adoc`: they name the record the project keeps, found by a `git grep` of the file name at the head; (c) the `doc/plans/README.adoc` row reads 'closed by PLAN-AR-11, annotated by PLAN-AR-19' where it reads 'Closed by PLAN-AR-19', and the five owed-outside rows PLAN-AR-19 wrote beside the AR-09, AR-10 and AR-11 rows for the registration are one row each with their owner, a test or check that the file carries no two rows for one owed item is stated or added; (d) the schema change of PLAN-AR-19 (`diagnostic_paths_outside_root` required in `job-record.schema.json`, the `baseline_debt_only` enum value of `change-ledger-record.schema.json`) is recorded where the pin test lists in-place v1 changes for both schemas, with the pin digest's ADR attribution corrected (ADR 072 is about job-record egress), and the `modules` pins and the `readmeAndDocsReadmeStayAmbiguous` test are labelled as pin tests; (e) the test hygiene of PLAN-AR-19: `assertTrue(!x)` becomes `assertFalse(x)`, the literals without a contract comment (`"src/App.java"`, `"ab"`, `"ab-cd"`, `"/work/plan"`, module names) come from generators or say in their display name that they are the contract, the dead `@Builder` on the `JoinIndex` record and the `java.util.function.Predicate` fully qualified name in `BuildLogParsers` are removed, the parameterised side-state test has a positive control per build family, and the linearity of the uncovered-changes join has a test with a generated large input. Each code claim fails at the head with a failing run id where it claims a defect.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-19.md`: the spec defects of PLAN-AR-19 (L1-1 to L1-12: the dead-link premise, the 'inherited design' claim, the D2(a)/(c) and D4(d)/(e) contradictions, the unsatisfiable adapter clause, the wrong type and file names), the surface drift of the PR, the unverifiable test-first claims of a squashed merge, the lane's review history, and the two debt-only labels beyond deliverable 1(c).
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp` and the provider plans: unchanged, in `doc/plans/owed-outside.adoc` (the `GateInputs` adapter, the registration of `ChangeLedgerRowStep`, the failure-gathering wiring, the `changed_lines` capture, the port implementations); a port that returns `Optional<ExistingTree>` (deliverable 2(c)) is a compile-level change for the assembly and is named as a row.
- Out of scope: the real-repository lifecycle test of the baseline worktree (owed to PLAN-PV-01 or the assembly, `pm-core` has no JGit), the gate step that reads the degraded verdict, the closure epic's plans that rewrite `JobSettlement.java`, and the catalogue-record defects of PLAN-AR-22 (it touches `BuildLogParsers`, `JobRecord` and `ArgumentCheck` for other concerns: appends on both sides).
- **Operator decisions owed (R07), put through `handle-open` before this plan is emitted (R22 point 3e):** (1) whether the fail-closed baseline verdict reports coverage debt when the base could not be obtained: decided by the orchestrator at confidence 75 as 'no' (restore ADR core-build/017, the documented and tested contract the base held, reversible by the operator; PLAN-AR-19's reversal had no decision and its spec's premise was false); (2) what a failed earlier settlement step does to the gate step: options are (i) `CHANGE_LEDGER_ROW` runs regardless of a failed `METRICS_ROW` or `WORKER_QUEUE_TASK` so a red run always records its failed row (the orchestrator's lean, confidence 65, because 'no failure loses the red row' is the stronger rule and the evidence chain is not served by dropping the row), (ii) it is skipped and the guide gives the reason (what the lane built, with no reason stated), (iii) it runs and records a degraded row. Under 70, so it is asked. The answer reaches this plan's mailbox if it is already running.
- ADR rule (R11): ADRs core-build/017 and 022 and runtime-job/033 are amended where they hold the decision, a superseding record where a decision is reversed (deliverable 1(a)), numbered at outline against `origin/main`.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (deliverable 2(e) removes the ones PLAN-AR-19 added).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` runs per module, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the `pm-runtime` branch ratio was 0.79824 at the merged head of PLAN-AR-15: say what it reads at yours).
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `BaselineVerdictEngine.evaluate` answers `baselineDebt(input.coverageFailures())` when `baseDiagnostics()` is null, where the base answered `List.of()` (ADR core-build/017 'the fail-closed verdict reports no debt').
  - verdict: corroborated | checked_at: f3d600dccf532652c9240008149d0c73230e76ae | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: BaselineVerdictEngine.evaluate lines 105-118 at the merge commit: baseDiagnostics()==null branch sets .baselineDebt(debt) from baselineDebt(coverageFailures); base commit f3d600dcc^1 line 110 answered List.of(); read by the orchestrator
- OBSERVED: `BaselineRedRow.explainsRed` returns true for any non-empty `baselineDebt` (`BaselineRedRow.java:157-166`), used at `ChangeLedgerRowStep.java:433`.
  - verdict: corroborated | checked_at: f3d600dccf532652c9240008149d0c73230e76ae | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: explainsRed BaselineRedRow.java:157-166 returns true when baselineDebt is non-empty, used at ChangeLedgerRowStep.java:433; read by the analysis leaf at the merge commit, not re-read by the orchestrator
- OBSERVED: `moduleDirectories` is built from the footprint's `modulePath` alone (`ChangeLedgerRowStep.java:309-310`) and `ChangeLedgerRowStepTest.moduleOutsideFootprintBuildOutputIsSideState` asserts the outside module's build output is recorded.
  - verdict: corroborated | checked_at: f3d600dccf532652c9240008149d0c73230e76ae | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: ChangeLedgerRowStep.java:309-310 moduleDirectories from footprintModules modulePath; ChangeLedgerRowStepTest.java:419-431 asserts outside/build/secret.txt is recorded; read by the orchestrator at the merge commit
- OBSERVED: the nine replaced links were GitHub permalinks to commit `a9f1006a0` whose target file exists, and `AdrLinkTargetsTest` skips every link containing `://`.
  - verdict: corroborated | checked_at: f3d600dccf532652c9240008149d0c73230e76ae | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: base ADR core-build/004 line 54 is a link to blob a9f1006a02f1.../doc/plans/build-parsers-and-gate-honesty.adoc; git cat-file -e a9f1006a0:doc/plans/build-parsers-and-gate-honesty.adoc succeeds; AdrLinkTargetsTest skips every path containing :// (read at the merge commit); read by the orchestrator
- HYPOTHESIS: a failed `METRICS_ROW` or `WORKER_QUEUE_TASK` skips `CHANGE_LEDGER_ROW` and no failed row is written (`JobSettlement.settle`) — confirm or refute by a run before deliverable 4(a) scopes on it (verify-at-outline).
- HYPOTHESIS: one refused line anywhere in the change ledger makes every green stamp `Failed` (`ChangeLedgerRowStep.snapshot`) — confirm or refute by a test before deliverable 4(c) scopes on it (verify-at-outline).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdictEngine.java`
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdict.java`
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktrees.java`
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktreePlan.java`
- `pm-core/src/main/java/de/planmarshall/core/build/DiagnosticPaths.java`
- `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java`
- `pm-core/src/main/java/de/planmarshall/core/build/TestCountSummaries.java`
- `pm-core/src/main/java/de/planmarshall/core/build/UncoveredChanges.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedger.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobSettlement.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/JobRecoveryStep.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- `pm-core/src/test/java/de/planmarshall/core/AdrLinkTargetsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineWorktreePlanTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/DiagnosticPathsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/FootprintLabelsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/TestCountSummariesTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/UncoveredChangesTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobSettlementTest.java`
- `pm-core/doc/adr/core-build/001-the-parsed-build-keeps-five-facts-apart.adoc`
- `pm-core/doc/adr/core-build/002-deliberate-changes-against-the-ported-parsers.adoc`
- `pm-core/doc/adr/core-build/003-the-six-remaining-parsers-and-their-deliberate-changes.adoc`
- `pm-core/doc/adr/core-build/005-the-coverage-model-and-the-xml-hardening.adoc`
- `pm-core/doc/adr/core-build/015-the-parsed-build-carries-the-skipped-tests.adoc`
- `pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc`
- `pm-core/doc/developer/core-build.adoc` [append]
- `pm-runtime/doc/developer/runtime-job.adoc` [append]
- `doc/specification/job-runtime/03-parsers-and-gates.adoc` [append]
- `doc/plans/owed-outside.adoc`
- `doc/plans/README.adoc`
- `doc/LogMessages.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents live below `pm-core/src/test/resources/` and `pm-runtime/src/test/resources/` and are written for the test (R19 allows a new fixture file beside its test).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-19 has landed (#1080). PLAN-AR-22 (staged) touches `BuildLogParsers`, `JobRecord` and `ArgumentCheck` for the catalogue records and appends to `doc/plans/owed-outside.adoc`: appends on both sides; the lane reads the head of `main` first. The closure epic's PLAN-CL-04, PLAN-CL-27, PLAN-CL-51 and PLAN-CL-55 d5 also rewrite `JobSettlement.java` or its Javadoc: the overlap prompt at emit decides the order; a rebase on the closure plan that lands first is the lane's step.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-23-baseline-separation-third-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
