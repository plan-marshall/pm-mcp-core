# PLAN-AR-33: The shipped npm and Python gates give the evidence, and a run that broke off gives none

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: build-parsers-and-gate-honesty (`done`); this plan reopens no package row of `doc/plans/README.adoc` and touches none

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-33-failure-evidence-of-the-shipped-npm-and-python-gates.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Write the test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` and `pm-core/doc/developer/core-buildsystem.adoc`. The ADRs named below are amended in place with a dated amendment section; no new ADR is expected.
- R12: no log record is added or changed.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at `main` `25dbf1c4e` (2026-12-26, #1247); at `03507fc10` (2026-12-27, #1300) no code file of the surface had changed. Re-read each point at the head you start from and say in the progress note what you found. A line number here may have moved.

## Objective

Since PLAN-AR-32 a parser says by count whether it filed every failure a log states (`ParsedBuild.everyFailureFiled`), and only then may a failure of the base explain a red. Reading that landing showed two kinds of gaps. **A run that broke off can look complete:** a pytest that dies while it loads `conftest.py` prints no line the evidence knows, and a run that stopped at its first failure (`pytest -x`, `jest --bail`) says nothing about the tests it did not reach, so a new failure of the plan can pass as the base's. **The commands this product ships never give the evidence:** `npm test --workspace {module}` always ends a red with npm's own error lines, which count as a second tool, and `ruff check .` prints a format the parser does not read. This plan closes both. It also lets the gates without tests take part: their logs do not name the modules they examined, so today their red is always the plan's, and a clean Python quality gate is no success at all.

## Provenance

- `landings/PLAN-AR-32.md` (PR #1247, merge `25dbf1c4e`): L3-1 and L3-6 (deliverable 1), L3-2, L3-4 and L3-5 (deliverable 2), L3-3 (deliverable 3), L2-1, L2-2 and L2-3 (deliverable 4). L1-1 and L1-2 of the same record: both gaps go back to the spec of PLAN-AR-32, which counted npm as a second tool without exception and asked for evidence only of a tool whose marker is in the log.
- Deliverable 5: condition 2(g) of PLAN-AR-32, open for ESLint and TypeScript in the same record; the operator's answer of 2026-12-26 ("1: yes") to the question whether the scope of the command decides which modules ESLint, TypeScript, ruff and mypy examined.
- Deliverable 6: found on 2026-12-26 while deliverable 5 was grounded; without it a clean Python quality gate never reaches the step that deliverable 5 changes.
- Deliverable 7: open points of `closing-register.md` in the same code (PLAN-AR-32 residue and L2-4, Gradle without the cut, PLAN-AR-29 L3-5, PLAN-AR-05 L1-2), folded in on the operator's word of 2026-12-26.
- Orchestrator's decisions of 2026-12-26, each above the threshold of 70: a run that an option stopped at a failure gives no evidence (78), a collection that stopped at its error keeps it (72); npm's lines about a failed script are no second tool when the log holds a failing Jest run for each (75); a `todo` test counts as skipped (80); the shipped ruff command asks for the `concise` format, the parser learns no second one (80).

## Deliverables

Seven deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **A run that broke off gives no evidence (tests first, R10).**
   - Done when: (a) A Python log is without evidence when it holds a line with which pytest or the interpreter ends before a count line: `ImportError while loading conftest '…'`, `<interpreter>: No module named <tool>` for pytest, mypy and ruff, and `Fatal Python error: …`, the last also behind the progress dots of a `-q` run. A test that prints such a line in its captured output gives up the evidence as well; the guide says so. (b) A pytest run that an option stopped at a failure (`!!! stopping after N failures !!!`, with several workers `!!! xdist.dsession.Interrupted: stopping after N failures !!!`) is without evidence: the tests it did not reach were never run. The two cases that state the opposite in `PythonFailureEvidenceTest.completeLogs` move to the unproven logs. (c) `Interrupted: N errors during collection` keeps its evidence, as a compile error that stops the build does; the guide names this as a limit. (d) A Jest run that ended before its last suite is without evidence: the failed, passed and skipped suites of a `Test Suites:` line are fewer than its total. A line `1 failed, 1 skipped, 4 passed, 5 of 6 total` is a whole run, because Jest leaves the skipped suites out of the first number. (e) Tests that fail at the base: each form of (a), (b) and (d) beside a filed and counted failure gives `false`; end to end in `ChangeLedgerRowStepTest`, a mypy error that stands on both sides with a pytest that dies in `conftest.py` on the plan's side gets a failed `build` row where the base writes `baseline_red`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A red of the shipped npm module test keeps its evidence (tests first, R10).**
   - Done when: (a) The lines npm prints after a failed script of a workspace (``npm error Lifecycle script `<name>` failed with error:`` and the lines of its block, also under the older prefix `npm ERR!`) are no marker of a second tool for Jest, provided that every npm error line of the log belongs to such a block and that the log holds a Jest run with a failing count for each block. Any other npm error (`npm error code ERESOLVE`), and a block without a failing Jest run (the script died before Jest started), leave the member `false`. (b) The dispatch of `BuildLogParsers` is unchanged. ESLint and TypeScript keep the strict rule, because the shipped lint command runs at the root of the project, where npm prints no error line of its own after a failed script (recorded with npm 11.21.3 on 2026-12-26); the guide says so. (c) A `Tests:` line with a `todo` part is read: Jest prints the parts in the order failed, skipped, todo, passed, total. The `todo` tests count as skipped, so a passing run with one is measured and has its success marker, and a run of `todo` tests alone stays without a marker. The test that uses `todo` as its example of an unreadable line takes another line; ADR `core-build/003` is amended. (d) `● Deprecation Warning:` is no failure, as `● Validation Warning:` is none. (e) Tests that fail at the base: a log of `npm test --workspace` recorded with an installed npm, on both sides, gives `baseline_red` end to end in `ChangeLedgerRowStepTest`; a red and a passing run with a `todo` test give their count, and the passing one a fresh row for `module-tests`; the deprecation block beside a failing test gives `true`. Controls that stay `false`: two blocks with one failing Jest run, and an `ERESOLVE` beside a failing Jest run.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The shipped Python quality gate prints what the parser reads (tests first, R10).**
   - Done when: (a) The `quality-gate` template of the `pyproject` record in `build-systems.json` is `-m ruff check . --output-format=concise`; the option wins over the project's own setting. (b) A test reads the shipped template and fails at the base; one more parses a log that ruff printed with these arguments and finds a located diagnostic for each finding and `everyFailureFiled`. (c) `core-buildsystem.adoc` says why the option is there, and `core-build.adoc` says that a command of the project's own without it leaves a red without located findings. (d) No other template changes. The run checks whether another place of this repository states the template, and changes it with this one.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The documents say what the evidence covers (no test; documentation).**
   - Done when: (a) Item 4 _Verdict_ of the job-runtime specification and the Javadoc of `PythonFailureEvidence` and `JestFailureEvidence` say of a run that ended early exactly what deliverable 1 builds. (b) The paragraph of `core-build.adoc` that begins with "Two limits remain" lists every known way in which a failure stays unseen: a tool without a known form, a Maven compile error without a file, a parallel Maven build whose logging hides the line about its threads, two goals of one project and one plugin, a run of mypy, ruff or pytest that was killed without a line of its own, and a collection that stopped at its error. (c) ADR `core-build/017` no longer names npm's lines after a failed script as a case that is given up for Jest. (d) `core-build.adoc` says that for a gate that claims tests the findings of mypy and ruff still name the source folder while the label of a Python module comes from its test path, so there the two must agree; a gate without tests follows deliverable 5. (e) The row of the `GateInputs` adapter in `doc/plans/owed-outside.adoc` says that the adapter parses with the cut of the log (`parse(String, boolean cut)`), because the overload without it answers as for a whole log and the registry's `ParseResult` does not carry the member.
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: documenter
5. **The scope of the command says which modules a gate without tests examined (operator, 2026-12-26; tests first, R10).**
   - Done when: (a) For a gate that claims no tests (not in `ChangeLedgerRowStep.TEST_GATES`) whose footprint modules are all npm modules or all Python modules, the examined population is the scope of the command: a command without a module covers every footprint module, a command with a module covers that module alone, and only where the row of the gate states that scope. The log is then not asked for its modules, neither for nor against. (b) Unchanged: every gate that claims tests, every Maven and Gradle module, and a footprint that mixes build systems; there the log decides, and an unknown population stays unknown. (c) Everything the step asks after the population stays: a red gets a `baseline_red` row only where every failure is filed and proven on the base, and a passing run its fresh row only with complete gate coverage. (d) The scope is what the arguments name. What the project's own `lint` script or a tool's configuration leaves out is not seen; ADR `core-build/019` and the guide name this as a limit. (e) ADR `core-build/019` is amended with a dated section that names the operator's decision; item 1 of Gate Honesty Verification and the sentence of item 4 that denies TypeScript and ESLint a `baseline_red` row say the new rule; the rows of ADR `035` that cite moved lines of `ChangeLedgerRowStep` are derived again. (f) The row of the `GateInputs` adapter in `doc/plans/owed-outside.adoc` says that the adapter supplies `selection` for every gate, not only for one that claims tests, and the footprint modules of the build system whose command ran. (g) Tests that fail at the base, end to end in `ChangeLedgerRowStepTest` for `quality-gate`: the same completely filed red of ESLint, of TypeScript and of ruff on both sides gives `baseline_red`, for ruff with findings below `src` and a module whose test path is below `tests`; a passing Python run gets its fresh row. Controls that stay without the row: a new finding beside an old one; a command scoped to another module; a scope the row does not state; the same ESLint log under `verify`; a footprint of an npm and a Maven module.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **A clean ruff or mypy run is a success (tests first, R10).**
   - Done when: (a) The passing lines `All checks passed!` of ruff and `Success: no issues found in N source files` of mypy are the positive success marker of a Python log, as row 7 of the Outcome Derivation asks (the tool's passing summary, where the tool prints one). Today only pytest's summary is, so the shipped `quality-gate` of a Python project ends `indeterminate` at exit `0` and never passes. (b) The marker counts only for a verb that claims no tests, by the same means and for the same reason as the install line of npm (ADR `runtime-job/018`): a log of `module-tests`, `verify`, `coverage` or `integration-tests` needs pytest's summary as before. (c) No marker where the log also files an error of any of the three tools, where a tool of the log prints its count of findings, or where ruff says that it found no Python files. (d) A clean `tsc` or ESLint run stays `indeterminate`: both print nothing, and the operator decided on 2026-11-09 that the log and not the exit code proves a success. The guide says in one sentence what this means for the shipped npm `quality-gate`. (e) ADR `runtime-job/016` is amended with a dated section; `03-parsers-and-gates.adoc` and `core-build.adoc` name the two lines beside the other markers. (f) Tests that fail at the base: a clean log of each tool under `pyproject:quality-gate` with exit `0` is `succeeded`. Controls that stay `indeterminate`: the same log under `pyproject:module-tests`, and ruff's line beside its warning that it found no Python files.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. **Small open points in the same code (closing register; operator, 2026-12-26).**
   - Done when: (a) The file of a Jest failure is the path alone: the run time Jest appends to the header of a slow suite (`FAIL src/a.test.js (5.213 s)`) is no part of it. Today it is, so the finding names a file that does not exist, and an old failure of a slow suite is blamed on the plan because two runs take a different time. A test that fails at the base covers the parser and, end to end, a `baseline_red` row for two different times. (b) The Gradle parser takes the cut of the log as the other parsers do, and a cut log never says that every failure is filed; its counts and its diagnostics do not change. A test fails at the base. (c) For ESLint and TypeScript every log the tests state as completely filed is also asserted as not complete when it was cut, and `parse(Path)` of the parsers that take the cut is tested. These are pin tests and are reported as such. (d) The Javadoc of `SettlementStep.Outcome.Failed` says that the cause is logged with its whole chain and that whoever builds it keeps every secret out of the messages, as `GateInputs` says already. (e) The Javadoc of `SeededWaitBudget` gives a wait key as its example of a wait key; the run reads the grammar of the key first and quotes it in the pull request.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

The plan adds its own entry to `doc/Traceability.adoc` beside the one of PLAN-AR-32, in the same form.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **When in doubt a failure is the plan's.** No case is added in which a failure nobody filed is excused; deliverable 2(a) accepts npm's lines only against a failing count in the same log.
- Not changed: which lines the parsers file and their text, except the file of a Jest failure (7(a)); the fingerprint and its pinned digests; in `ChangeLedgerRowStep` everything but the question of the population (5); `BaselineRedRow`, `MavenFailureEvidence`, `GradleFailureEvidence`, `OutcomeDerivation`, every format version (R13). The catalogue changes in one argument list and in no member.
- Not taken here: the points that stay in `closing-register.md` of the epic; and a success for a clean `tsc` or ESLint run, which the operator decided against on 2026-11-09 (ADR `runtime-job/016`). Anything the run finds beyond this spec is recorded in its landing message, not built.
- Owed outside (R24): only the wording of the adapter's row, deliverables 4(e) and 5(f).
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Recorded logs: npm, Jest, pytest and ruff run in a temporary directory outside the repository, with no change to the machine's own installation. Where a tool cannot be run, the form comes from its published source, and the pull request says so.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests) and `EpicWorktreeTest.deletedWorktreeRecreated` fail; `land-spec` keeps the list and says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `PythonFailureEvidence.UNCOUNTED` holds no form for a `conftest.py` that cannot be loaded, for a missing module of the interpreter or for a fatal error of it, and a pytest without a banner and a count line agrees with zero filed entries — read at `PythonFailureEvidence.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: PythonFailureEvidence.java UNCOUNTED: twelve forms, none of these; everySessionEnded opens a session only at a banner; pytest 9 prints ImportError while loading conftest without banner, count or ERROR prefix (_pytest/config/__init__.py)
- OBSERVED: `STOPPED_AT_A_FAILURE` accepts `stopping after N failures` and `Interrupted: N errors during collection`, and `PythonFailureEvidenceTest.completeLogs` states both as complete — read at both files.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: PythonFailureEvidence.STOPPED_AT_A_FAILURE and three cases of completeLogs: a collection that stopped, a run that stopped, several workers that stopped
- OBSERVED: `JestFailureEvidence.everySuiteIsFiled` reads the total of a `Test Suites:` line only for its presence — read at `JestFailureEvidence.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: JestFailureEvidence.TOTAL is used with find() alone; getSummary of @jest/reporters prints N of M total when fewer suites ran, with the skipped ones left out of N
- OBSERVED: `NpmTool.NPM` is marked by every line that starts with `npm ERR!` or `npm error`, and `isMarkedByAnother` makes Jest's member `false` for it — read at `NpmTool.java` and `JestOutputParser.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: NpmTool.NPM marker (?m)^(?:npm ERR!|npm error); JestOutputParser sets the member only without NpmTool.JEST.isMarkedByAnother
- OBSERVED: the shipped `module-tests` template of npm is `test` with `--workspace {module}`, and the shipped `quality-gate` template of pyproject is `-m ruff check .` — read at `build-systems.json`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: build-systems.json lines 68 and 92
- OBSERVED: the `SUMMARY` pattern of the Jest parser knows failed, skipped, passed and total, so a line with a `todo` part leaves the count unmeasured, and a passing `module-tests` gate without a measured count is not stamped fresh — read at `JestOutputParser.java` and `ChangeLedgerRowStep.populationProblem`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: JestOutputParser.SUMMARY has no todo group; reportsAnUnreadSummaryAsUnmeasured pins it; ChangeLedgerRowStep.populationProblem asks a module-tests gate for Measured counts
- OBSERVED: the parser reads ruff's findings only as `path:line:column: CODE message` — read at `PyprojectOutputParser.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: PyprojectOutputParser.RUFF_DETECT and ruffDiagnostics; core-build.adoc says the default format leaves a count without filed lines
- HYPOTHESIS: npm 10, 11 and 12 print the block of a failed workspace script with every line under the npm prefix — confirm with a recorded run at the start (verify-at-outline); read in the source of npm 11.21.3 alone. A form that differs narrows 2(a) to the versions it holds for.
  - verdict: corroborated | checked_at: 9b1dc6f8f | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: recorded runs of npm 10.9.11, 11.21.3 and 12.2.3 in #1308; npm 8.19.4 to 10.2.0 print an older form, read as well
- HYPOTHESIS: ruff prints another format than `concise` by default, and `--output-format=concise` keeps the count line `Found N errors.` — confirm with a recorded run at the start (verify-at-outline); a refutation of the first half leaves deliverable 3 as a pin.
  - verdict: corroborated | checked_at: 9b1dc6f8f | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: recorded run of ruff 0.17.8 in #1308: the default is another format, concise keeps the count line
- OBSERVED: the step asks `FootprintLabels.evaluate` over the population of the log for every gate, before the baseline verdict and before a fresh row, and `GateInput.selection` already carries the module the command was scoped to — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: populationProblem is asked by stampPassing and stampRed; leftOutTests reads selection.moduleScope for TEST_GATES alone; the parsers of ESLint and TypeScript set no population
- OBSERVED: `PyprojectOutputParser` sets the success marker from pytest's summary alone, and exit `0` without a marker is `indeterminate` by row 8 — read at `PyprojectOutputParser.java` and `OutcomeDerivation.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: successMarker = hasPassedSummary(lines) inside hasPytestOutput; no main or test source names All checks passed or no issues found; OutcomeDerivation.ended row 8
- OBSERVED: the file of a Jest failure is everything behind `FAIL` in the suite header, the run time included, and the Gradle parser is called without the cut — read at `JestOutputParser.java` and `BuildLogParsers.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 4acd182c6: FAIL_HEADER captures (.+) and currentFile takes it, while SUITE_HEADER leaves the parenthesis out; compiled() ignores the cut for gradle and GradleOutputParser has no overload for it
- HYPOTHESIS: ruff prints `All checks passed!` and mypy `Success: no issues found in N source files` for a clean run, and ruff prints a warning beside its line where it found no Python files — confirm with recorded runs at the start (verify-at-outline); a form that differs is taken as printed.
  - verdict: corroborated | checked_at: 9b1dc6f8f | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: recorded runs of ruff 0.17.8 and mypy 2.5.0 in #1308

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PythonFailureEvidence.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestFailureEvidence.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/NpmTool.java`
- OBSERVED: `pm-core/src/main/resources/catalogues/build-systems.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PythonFailureEvidenceTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestFailureEvidenceTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordsParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/003-the-six-remaining-parsers-and-their-deliberate-changes.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc`
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-core/doc/developer/core-buildsystem.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PopulationCheck.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PopulationCheckTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FootprintLabelsTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildOutputParserTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-job/016-the-npm-passing-summary-is-the-success-marker.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/GradleOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/EslintOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/TypeScriptOutputParserTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SeededWaitBudget.java`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: every plan appends to `doc/Traceability.adoc`, so the run reads the head of `main` first and keeps both hunks.
- Adjacent to: `OutcomeDerivation` reads the success marker of deliverable 6 and is not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-33-failure-evidence-of-the-shipped-npm-and-python-gates.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
