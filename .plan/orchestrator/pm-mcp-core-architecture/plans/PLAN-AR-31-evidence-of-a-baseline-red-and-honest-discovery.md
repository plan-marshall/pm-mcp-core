# PLAN-AR-31: A base failure explains a red only where the log names what failed, and four checks stop dropping what they cannot read

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: build-parsers-and-gate-honesty (`done`) and domain-extensions-and-architecture (open on work of `plan-marshall-mcp` alone); this plan reopens no package row of `doc/plans/README.adoc` and touches none

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-31-evidence-of-a-baseline-red-and-honest-discovery.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Write the test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc`, `pm-core/doc/developer/core-discovery.adoc`, `pm-core/doc/developer/core-architecture.adoc` and `pm-runtime/doc/developer/runtime-job.adoc`. The ADRs named below are amended in place with a dated amendment section; no new ADR is expected.
- R12: no log record is added or changed.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at `main` `e04964031` (2026-12-24, after #1222). Re-read each point at the head you start from and say in the progress note what you found. A line number here may have moved.

## Objective

Five places of the two packages of this epic answer with more certainty than they have. A red gate is recorded as the base's although the log does not name everything that failed. A run whose tests were filtered out can be stamped fresh, although the specification says it is rejected. A dimension a gate did not run is named nowhere. The Maven discovery parser loses the dependencies of a module over one foreign line and reports the module as read. The key of the Gradle discovery job does not cover the convention plugins the job reads, so old output is reused. **The common rule: what a check cannot read or did not run is reported as that, and never counts as passed.** None of the five is live before the assembly calls it, so this is the time.

## Provenance

- `landings/PLAN-AR-30.md` (PR #1219, merge `1e5cc97ef`): L3-1 and L3-2 (deliverable 1), L3-3, L3-4 and L3-5 (deliverable 5). L1-1 of the same record: PLAN-AR-30's spec asked for both halves of L3-2, a contradiction of the orchestrator; condition (c) of its deliverable 2, "a red with a located baseline error beside the generic lines still gets its row", is narrowed here to a log whose failures are all filed.
- `landings/PLAN-AR-04.md` L2-3 and L3-9 (deliverable 2), `landings/PLAN-AR-13.md`, minors on the junk key and on `buildSrc` and `from files` (deliverables 3 and 4), `landings/PLAN-AR-12.md`, minor on the Javadoc of the snapshot, and `landings/PLAN-AR-27.md` M-3 (deliverable 5): kept as minors at the time and raised by the re-read of all minors on 2026-12-24.
- Orchestrator's decisions of 2026-12-24, each above the threshold of 70: an allow-list instead of the closed list of generic lines (80); completeness per failed Gradle task (75); the test filter is judged by the settlement step (80); a dimension that could have run and did not is degraded (80); an unread dependency tree is an unreported module (80); the wider Gradle key (75).

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **A base failure explains a red only where it names what failed, and a Gradle red only where every failed task is accounted for (tests first, R10).**
   - Done when: (a) The closed list of generic result lines is replaced by the opposite rule: a baseline diagnostic explains a red when it has error severity and names what failed, which is one of: it has a file; it is the line that names a failing test (`BuildToolLines.isFailingTest`); it names the artifact that could not be resolved (Maven's `Failed to execute goal on project …`, a `DEPENDENCY_ERROR`). Every other line without a file explains nothing. Tests that fail at the base: `1: Task failed with an exception.` and `org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':x'.` alone, on both sides, give a failed `build` row. (b) Every other parser family (pytest, Jest, TAP, ESLint, TypeScript, npm) is read for the error lines without a file it files; a form that names a failing test or an unresolved package is added to the rule with a test, and the result is stated per family in the pull request. (c) `ParsedBuild` gets one new member that says whether the parse filed a diagnostic for every failure the log states; its shorter constructors set it, a builder that does not set it leaves it `false`, and `ChangeLedgerRowStep` writes no `baseline_red` row for a failure where it is `false` but a failed `build` row whose report says so. (d) The Gradle parser sets it only when the log names at least one failed task, no block `What went wrong:` is without a failed task, and each failed task has its evidence: a test task by a count line of its own with a failing count, and by as many filed lines naming a failing test as the counts state; a compile task by a `N errors` or `1 error` line of its own, and by as many filed located compile errors as those lines state; any other failed task has none. (e) Tests that fail at the base, each settled end to end in `ChangeLedgerRowStepTest`: an old located compile error on both sides beside a new `error: missing return statement` on the plan side; an old failing test on both sides beside a failing task whose findings the parser does not file; the first also with `--continue` over two tasks. Each gives a failed `build` row. (f) Controls that keep their `baseline_red` row: the recorded Maven and Gradle cases of PLAN-AR-30, and `gradle-failure-real.log` on both sides. (g) The Maven parser sets the member to `true`, because it files every `[ERROR]` and `[WARNING]` line; a finding a plugin prints at `[INFO]` only is a stated limit. The same failing test with another cause counts as the base's failure, because the test is what is compared; this is stated too. (h) A red that rests on coverage debt keeps its rule of ADR `core-build/024` unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A run whose tests were filtered out is not stamped fresh, and a dimension that did not run is named (tests first, R10).**
   - Done when: (a) `ChangeLedgerRowStep.GateInput` carries the `TestScopeDivergence.Selection` of the invocation as a required member. For the gates that claim tests (`test`, `module-tests`, `verify`, `coverage` and `integration-tests`, by their gate notation) the step asks `TestScopeDivergence.detectExclusion` before it writes a row. (b) A passing run with a test filter, a skipped-test property or a switched-off test compilation that touches a modified module gets no row, and the report names the reason; a failing one gets a failed `build` row and never a `baseline_red` one. Both fail at the base. (c) A run scoped to one module whose row names that module in `modules` is not rejected for its scope: the row states the scope and the freshness gate reads it. Only a scope the row does not state is a divergence. A whole-tree run without filter or skip property is stamped as today. (d) `GateFacts.derive` lists a dimension the gate performs, that could have run at this scope and was not attempted as degraded with a reason that says so; the verdict is then `PARTIAL`, or stays as it is when the caller declared no scope. The Javadoc of `GateFacts.Uncovered` says where such a dimension is named. The test fails at the base. (e) Item 3 of _Gate Honesty Verification_ in the job-runtime specification, ADR `core-build/015`, the developer guides and the entry of `doc/Traceability.adoc` that calls the detection applied say what the step does; the row of the `GateInputs` adapter in `doc/plans/owed-outside.adoc` names the selection the adapter supplies.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A Maven dependency tree that was not read never reads as a module without dependencies (tests first, R10).**
   - Done when: (a) Between the banner of a tree and its root line, `MavenDiscoveryOutputParser` skips a line that is not the root coordinate of the module the banner names, and reads on; `Downloading from central: …` and a `[WARNING]` line with four or more colons there leave the module's edges complete and create no module of their own. Both fail at the base. (b) A module whose tree is missing, has no readable root or is cut off by the end of the output, or that holds a branch line whose coordinate cannot be read, is `reported: false`, so `BuildSystemEdgeResolvers.deriveFromJobOutput` answers `NOT_RUN` and never `RAN` with missing edges; proven through the resolver. (c) `DiscoveryJobOutput` admits diagnostics, and nothing else, on an output that did not report the module, so the reason is kept; its Javadoc says so, and the stored form is written and read back with them. (d) `GradleDiscoveryOutputParser` sets `reported(true)` without condition as well: it gets the same rule for a missing, cut-off or unreadable dependency report, with tests. (e) The developer guide `core-discovery.adoc` and ADR `core-discovery/006` state the rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The key of a discovery job covers the build logic the job reads (tests first, R10).**
   - Done when: (a) For Gradle, `DiscoveryJobKey` also selects every `*.gradle` and `*.gradle.kts` file, every file below a `buildSrc/` directory, and every file below a build that a settings file names literally with `includeBuild`; a settings file whose `includeBuild` argument is an expression selects every file of the listing with the ending `.gradle`, `.kts`, `.kt`, `.java` or `.groovy`. (b) The Groovy form `from files("x.toml")` without the outer parenthesis is read as a named catalog, and one with an expression selects every `.toml` file, as the Kotlin form does. (c) For Maven, every file directly in a `.mvn` directory is selected, `extensions.xml` included. (d) A test per rule fails at the base: a changed convention plugin in `buildSrc/src/main/kotlin` and one in an included `build-logic` give `RUN`. A `README.md` outside these trees still leaves the key unchanged. (e) The Javadoc of the class, `core-discovery.adoc`, and ADRs `core-discovery/005` and `core-discovery/006` list the set as it is; the row of the Maven and Gradle discovery jobs in `doc/plans/owed-outside.adoc` says that the listing the caller hands over holds these files.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The documents say what the code does, and one unused method goes.**
   - Done when: (a) The Javadoc of `BuildToolLines` and ADR `core-build/016` no longer say that the line of a failing test is read "with or without the `--`"; they say which form is read without it. (b) ADR `core-build/024` and ADR `core-build/017`, item 4 _Verdict_ of the job-runtime specification, the schema description of `proof_source` where it is touched, and `core-build.adoc` state the rule of deliverable 1; no document still says that a task whose findings are not filed gets no `baseline_red` row because of the list of generic lines. (c) `BuildToolLines.failingTests` counts a test that fails at two lines once, or its Javadoc and `core-build.adoc` say that it counts twice and why no wrong row follows; the run picks and states which. (d) `BuildLogParsers.isTestCountSummary` and the method of its `Parser` are removed with the tests that alone call them, unless deliverable 1 uses them. (e) The Javadoc of `ModuleDiscoverySnapshot` says that `diagnostics` also holds the notes on excluded modules, a third-party project root and unreadable ignored paths. (f) `core-architecture.adoc` states the nesting bound of the enrichment document without a library version, or with the managed one.
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: documenter

The plan adds its own entry to `doc/Traceability.adoc` beside the one of PLAN-AR-30, in the same form.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **When in doubt a failure is the plan's, and an unread fact is unread.** Deliverable 1 knowingly gives up some true `baseline_red` rows (a Kotlin compile error, which has no count line; a dependency failure of a Gradle task; an enforcer line of Maven). They become failed `build` rows; that is the intended direction.
- Not changed: which lines the parsers file and their text (the expected outputs are ported from the original), the fingerprint and its three pinned digests, `FreshnessGate`, `BarrierEvaluator`, every format version (R13).
- Not taken here, accepted or recorded in `closing-register.md` of the epic: Maven modules a profile declares (deliberate and pinned, ADR `core-discovery/005`), and the other minors of the landing records. Anything the run finds beyond this spec is recorded in its landing message, not built.
- Owed outside (R24): two existing rows of `doc/plans/owed-outside.adoc` are extended (deliverables 2 and 4); no row is added.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included and with no `--timeout`. A build that outlasts the 600 s Bash bound is started in the background and its log read to the end. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests) and `EpicWorktreeTest.deletedWorktreeRecreated` fail; `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` is flaky and can drop the pull request from the merge queue.
- ADR `doc/adr/035` names each generic catch by its line and `CatchAuditAdrTest` checks that: line numbers this plan moves in `ChangeLedgerRowStep` are corrected there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `BuildToolLines.isGenericResult` holds a closed list without the line `N: Task failed with an exception.` and without the `TaskExecutionException` line — read at `BuildToolLines.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: isGenericResult compares with GRADLE_FAILURE, the banner, the prefix of a failed task and Maven's failed goal, and nothing else
- OBSERVED: `BaselineRedRow.explainedByBaselineError` accepts every error-severity baseline diagnostic that is no test-count summary and no line of that list — read at `BaselineRedRow.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: explainedByBaselineError: severity ERROR, no TestCountSummaries.isSummary, no isGenericResult
- OBSERVED: `GradleOutputParser.filedDiagnostic` drops a line whose category is `OTHER`, and `missing return statement` is in no Gradle pattern — read at `GradleOutputParser.java` and `JvmCategoryPatterns.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: GradleOutputParser.filedDiagnostic returns empty for Category.OTHER; no pattern of gradleOverrides() or base() holds the text
- OBSERVED: `TestScopeDivergence.detectExclusion` has no caller in any `src/main`, and `ChangeLedgerRowStep.GateInput` has no member for the selection — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: git grep detectExclusion over src/main finds the definition alone; the 20 members of GateInput hold no selection
- OBSERVED: `GateFacts.Uncovered.split` puts a dimension that is in `gateDimensions` and in `couldRun` and was not attempted into none of its three lists — read at `GateFacts.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: notAtThisScope needs a dimension outside couldRun, notByThisGate one outside gateDimensions, undeclared is empty when both are given
- OBSERVED: `MavenDiscoveryOutputParser` takes the first line after the banner as the root line, and its output is always `reported(true)` — read at `MavenDiscoveryOutputParser.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: read() hands the first non-empty line to root(); output() sets reported(true) without condition
- OBSERVED: `BuildSystemEdgeResolvers.deriveFromJobOutput` reads the outcome and `reported()` and never the diagnostics — read at `BuildSystemEdgeResolvers.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: deriveFromJobOutput reads outcome(), reported() and moduleDependencies(); diagnostics() is not called
- OBSERVED: `DiscoveryJobKey` selects Gradle files by five fixed names and the version catalogs — read at `DiscoveryJobKey.java`.
  - verdict: corroborated | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: GRADLE_DESCRIPTORS holds settings.gradle(.kts), build.gradle(.kts) and gradle.properties; the rest are version catalogs
- HYPOTHESIS: Gradle prints `N: Task failed with an exception.` for several failed tasks of one build — read in the class `BuildExceptionReporter` of Gradle 9.8.1; confirm with a log at the start (verify-at-outline); a refutation leaves the case as a constructed one.
  - verdict: unverifiable | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: read in the class of Gradle 9.8.1, no recorded log holds several failed tasks; the run needs its own log
- HYPOTHESIS: Maven prints a download or warning line between the banner of `dependency:tree` and the root line on a cold cache — confirm with a log at the start (verify-at-outline); a refutation leaves the case as a constructed one.
  - verdict: unverifiable | checked_at: e04964031 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the compiled template has no -ntp; no recorded log of a cold cache exists; the run needs its own log

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BuildToolLines.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/MavenOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/GateFacts.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BuildToolLinesTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictRecordedLogTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/GradleOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/ParsedBuildTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/ParsedBuildBuilderContractTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveryJobOutput.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/DiscoveryJobOutputTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/BuildSystemEdgeResolversTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryJobKey.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryJobFacts.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoverySnapshot.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobKeyTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobFactsTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/015-the-parsed-build-carries-the-skipped-tests.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/016-the-failure-fingerprint-normalises-the-message-once.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/024-the-fail-closed-verdict-reports-no-debt-and-the-red-needs-a-measured-cause.adoc`
- OBSERVED: `pm-core/doc/adr/core-discovery/005-the-module-set-rule-and-the-digest-coverage.adoc`
- OBSERVED: `pm-core/doc/adr/core-discovery/006-the-discovery-job-output-is-parsed-once-and-recorded-with-its-outcome.adoc`
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-core/doc/developer/core-discovery.adoc`
- OBSERVED: `pm-core/doc/developer/core-architecture.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: every plan appends to `doc/Traceability.adoc`, so the run reads the head of `main` first and keeps both hunks.
- Adjacent to: `TestScopeDivergence` and `BaselineVerdictEngine` are called, not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-31-evidence-of-a-baseline-red-and-honest-discovery.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
