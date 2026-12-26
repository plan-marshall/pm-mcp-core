# PLAN-AR-32: A failure of the base is recognised again for npm, Python and several failing Maven modules

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: build-parsers-and-gate-honesty (`done`) and domain-extensions-and-architecture (open on work of `plan-marshall-mcp` alone); this plan reopens no package row of `doc/plans/README.adoc` and touches none

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-32-completeness-evidence-for-every-build-system.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Write the test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` and `pm-core/doc/developer/core-discovery.adoc`. The ADRs named below are amended in place with a dated amendment section; no new ADR is expected.
- R12: no log record is added or changed.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at `main` `37d5984cb` (2026-12-25, after #1231). Re-read each point at the head you start from and say in the progress note what you found. A line number here may have moved.

## Objective

A red gate gets a `baseline_red` row only where the parser says that it filed a diagnostic for every failure the log states (`ParsedBuild.everyFailureFiled`, PLAN-AR-31). That is right, but only the Maven and the Gradle parser can say so. For npm and Python projects the answer is always `false`, so a failure that already stands on the base is always blamed on the plan. The Maven parser says `false` as well as soon as two modules have failing tests under `--fail-at-end`, because their goal lines are equal in the part the deduplication reads. **The tools print how many failures they found. Each parser compares that number with what it filed, and says `true` only where the two agree.** Where a log states no number, or says that something failed that nobody counted, the answer stays `false`.

## Provenance

- `landings/PLAN-AR-31.md` (PR #1230, merge `fba056c53`): L3-2 (deliverable 1), L3-1 (deliverables 2 and 3), L3-3 and L3-4 (deliverable 4). L1-1 of the same record: the spec of PLAN-AR-31 widened the rule for the forms of these tools and switched it off for them in the same deliverable, a contradiction of the orchestrator.
- Orchestrator's decisions of 2026-12-25, each above the threshold of 70: two closed endings of a Maven goal line lose nothing (80); a parser may say `true` by count, for one tool or for several whose counts all agree (75); TAP and npm's own errors stay `false` (80); an unknown line in a Maven tree makes the module unread (75).

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **Two Maven modules with failing tests keep the row (tests first, R10).**
   - Done when: (a) An error line dropped as the duplicate of another one is no lost failure where both are the goal line `Failed to execute goal <goal> on project <project>: <ending>` of a plugin goal, differ in the project alone, and the ending is `There are test failures.` or begins with `Compilation failure`. Maven prints each failing test and each compile error on an `[ERROR]` line of its own, and the parser files those. (b) Every other pair still counts as lost: another ending (`Some Enforcer rules have failed.`, a crashed test process, a missed coverage check), another goal, or one line of the pair in another form. The existing test with the enforcer lines stays green. (c) Tests that fail at the base: a parse of two surefire goal lines with their failing tests has `everyFailureFiled`, and the same red on both sides is `baseline_red`, settled end to end in `ChangeLedgerRowStepTest`; the same for two modules that do not compile. (d) Controls that stay a failed `build` row: a second module that fails on the plan side only, with a new failing test; and one whose test process crashed. (e) Which lines are filed, their text and the deduplication are unchanged; the expected outputs are ported from the original.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **ESLint, TypeScript and Jest say by count whether every failure is filed (tests first, R10).**
   - Done when: (a) ESLint: `true` when the log has at least one summary `✖ N problems (E errors, W warnings)`, the summaries can be read, and the filed errors are as many as the stated ones, with at least one. (b) TypeScript: `true` when every line that holds `error TSnnnn` is filed, at least one is, and each count line `Found N errors` the log prints agrees with the filed ones; an error without a file, such as an unknown compiler option, leaves it `false`. (c) Jest: `true` when the `Tests:` lines can be read, the filed failing tests are as many as they state, and each suite that failed to run is filed; a missed coverage threshold (`Jest: … coverage threshold … not met`), a suite count that is higher than the suites with a filed failure, or a block that was not filed leaves it `false`. (d) A failure dropped as a duplicate is one filed failure too few in each of the three. (e) A log that carries the marker of a second tool of the npm family is `false`: `BuildLogParsers` hands it to one parser, and the findings of the other are not read. The run picks where this is decided and says so. (f) A log whose head was cut is `false`; the way the cut reaches the parser is the run's choice. (g) Tests that fail at the base: for each tool a recorded log on both sides gives `baseline_red` end to end in `ChangeLedgerRowStepTest`, and each `false` case above gives a failed `build` row or a `false` member. (h) TAP and npm's own error blocks stay `false`, and the guide says why: a TAP `not ok` can be a suite, so the counts of tests and lines do not compare, and npm states no number.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **pytest, mypy and ruff say by count whether every failure is filed (tests first, R10).**
   - Done when: (a) Each of the three whose marker is in the log has its evidence: pytest where the filed `FAILED` and `ERROR` entries are as many as the `failed` and `error` counts of its summaries state, mypy where `Found N errors in M files` agrees with the filed ones, ruff where `Found N errors.` agrees with the filed ones. The member is `true` only when at least one of them failed and every one that is in the log has its evidence. (b) A count line whose tool has no filed line, a log without the count line of a tool that filed an error, pytest's `INTERNALERROR` and an unreached coverage threshold (`FAIL Required test coverage of …`) leave it `false`. (c) The count lines of mypy and ruff are told apart by their form, and a line that fits neither is no evidence. (d) A log whose head was cut is `false`. (e) Tests that fail at the base: a pytest red and a red of two tools, each on both sides, give `baseline_red` end to end in `ChangeLedgerRowStepTest`; a new failing test, and each case of (b), give a failed `build` row or a `false` member. (f) Where two failures leave one diagnostic, the count is one too few and the member is `false`; stated in the guide.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The Maven tree in other characters is not read as an empty one, and the documents say what the code does (tests first for (a), R10).**
   - Done when: (a) A line inside a Maven dependency tree that is neither a branch, nor `No dependencies`, nor a line the build prints itself (`[WARNING]`, `[ERROR]`, `Downloading from`, `Downloaded from`) makes its module `reported: false` with the line as the diagnostic. A tree printed with `-Dtokens=extended` and one with `-Dtokens=whitespace` fail at the base, where the module is reported without dependencies. (b) The Javadoc of the parser, `core-discovery.adoc` and ADR `core-discovery/006` no longer say that every line that is no branch costs no dependency. (c) The Javadoc of `BuildToolLines.failingTests` and `core-build.adoc` no longer say that a new failing test whose lines are not filed raises the failing count; they name `everyFailureFiled` as what protects. (d) ADR `core-build/017`, item 4 _Verdict_ of the job-runtime specification, the Javadoc of `ParsedBuild` and `core-build.adoc` state the rule of deliverables 1 to 3 per tool; no document still says that every parser but Maven's and Gradle's leaves the member `false`, or that no gate of npm or Python gets a `baseline_red` row.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

The plan adds its own entry to `doc/Traceability.adoc` beside the one of PLAN-AR-31, in the same form.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **When in doubt a failure is the plan's.** A parser says `true` only on a number the log states; no case is added in which a failure nobody filed is excused. Where a recorded log shows that a count cannot be compared for a tool, that tool stays `false` and the pull request says so.
- Not changed: which lines the parsers file and their text (the expected outputs are ported from the original), the fingerprint and its pinned digests, `BuildToolLines.namesWhatFailed`, `GradleFailureEvidence`, `FreshnessGate`, `BarrierEvaluator`, every format version (R13).
- Not taken here, recorded in `closing-register.md` of the epic: the Jest separator in a Maven or Gradle text, the lock and wrapper files outside the discovery key, a test process that crashes after Gradle's count line. Anything the run finds beyond this spec is recorded in its landing message, not built.
- Owed outside (R24): nothing new. A row of `doc/plans/owed-outside.adoc` changes only if the adapter has to supply another fact.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. A build that outlasts the 600 s Bash bound is started in the background and its log read to the end. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests) and `EpicWorktreeTest.deletedWorktreeRecreated` fail.
- ADR `doc/adr/035` names each generic catch by its line and `CatchAuditAdrTest` checks that: line numbers this plan moves in `ChangeLedgerRowStep` are corrected there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `EslintOutputParser`, `TypeScriptOutputParser`, `JestOutputParser`, `TapOutputParser`, `NpmErrorParser` and `PyprojectOutputParser` build their `ParsedBuild` with the builder and do not set `everyFailureFiled`, so it is `false` — read at each class.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: git grep over src/main: six parsers call ParsedBuild.builder() without the member, MavenOutputParser and GradleOutputParser alone pass it
- OBSERVED: `ChangeLedgerRowStep.failedRowOfUnexplainedRed` records a failed `build` row wherever a base error would explain the red and `everyFailureFiled` is `false` — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: ChangeLedgerRowStep.java:682: explainsRed(verdict, false) and not everyFailureFiled gives a failed build row
- OBSERVED: the deduplication key holds the first 100 characters of the message, and the goal lines of surefire are equal up to `(default-test) on p` — read at `DiagnosticCollector.java` and in recorded builds of this repository with two failing modules.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: three recorded builds of 2026-12-24 and 2026-12-25 hold the pair pm-workflow and pm-provider-git; cut at 100 characters both read the same
- OBSERVED: `BuildLogParsers.npm` hands a log to the first tool of the family whose marker it holds and to no other — read at `BuildLogParsers.java`.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: BuildLogParsers.npm returns at the first marker: TypeScript, ESLint, Jest, TAP, npm
- OBSERVED: the cut of a log reaches the Maven parser alone; the registry drops it for Gradle, npm and Python — read at `BuildLogParsers.java`.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: BuildLogParsers.compiled: the maven lambda passes cut, the gradle, npm and pyproject ones do not
- OBSERVED: `EslintOutputParser` already reads the stated error count, and the recorded logs of TypeScript, Jest and pytest hold their count lines — read at `EslintOutputParser.java` and in `pm-core/src/test/resources/ported/build`.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: EslintOutputParser.problemCounts; recorded logs hold Found 3 errors in 3 files, Tests: 2 failed, 5 passed, 7 total, and pytest summaries
- OBSERVED: a line of a Maven tree that starts with none of `+`, `\` and `|` is a diagnostic of a module that stays reported — read at `MavenDiscoveryOutputParser.java`.
  - verdict: corroborated | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: looksLikeBranch reads +, backslash and pipe; dependency() adds a diagnostic without unread for every other line
- HYPOTHESIS: `dependency:tree` with `-Dtokens=extended` and with `-Dtokens=whitespace` prints branches that start with none of these characters — confirm with a run at the start (verify-at-outline); a refutation leaves 4(a) as a pin.
  - verdict: unverifiable | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: known from the plugin's documentation, no recorded log holds such a tree; the run needs its own log
- HYPOTHESIS: Maven prints each failing test and each compile error of a module on an `[ERROR]` line of its own beside the goal line — confirm in a recorded build with two failing modules (verify-at-outline); a refutation narrows 1(a) to the ending it holds for.
  - verdict: unverifiable | checked_at: 37d5984cb | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: holds in the recorded builds read for surefire; the pair of two modules that do not compile was not found in one log

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/DiagnosticCollector.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/MavenOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BuildToolLines.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/EslintOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/TypeScriptOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParser.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/MavenOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/EslintOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/TypeScriptOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParserTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc`
- OBSERVED: `pm-core/doc/adr/core-discovery/006-the-discovery-job-output-is-parsed-once-and-recorded-with-its-outcome.adoc`
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-core/doc/developer/core-discovery.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: every plan appends to `doc/Traceability.adoc`, so the run reads the head of `main` first and keeps both hunks.
- Adjacent to: `ChangeLedgerRowStep` and `BaselineRedRow` read the member and are not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-32-completeness-evidence-for-every-build-system.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
