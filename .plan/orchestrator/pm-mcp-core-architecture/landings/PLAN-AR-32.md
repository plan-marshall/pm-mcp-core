# Landing Analysis: PLAN-AR-32 — A failure of the base is recognised again for npm, Python and several failing Maven modules

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1247 (merge `25dbf1c4eebce0bb5cac1883e991ec06fa8c270a`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-26 from the inbox message `rb-ar-32-completeness-evidence-for-every-build-system-001.md` (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1247 is `merged` at `25dbf1c4e`, parent `c0e897abe`; 34 files, +1972/-147. The run reports `deliverables_done=3` of 4, and the reading agrees: 22 of the 23 lettered conditions are met, 2(g) partly.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Two Maven modules with failing tests keep the row | shipped, stricter than asked | `BuildToolLines.isSameGoalOfAnotherProject`, `DiagnosticCollector.sameFailure`, `MavenFailureEvidence` (asks for the count line of each project, because `failsafe:verify` alone prints no test) |
| D2 ESLint, TypeScript and Jest by count | shipped but for 2(g) for ESLint and TypeScript | `EslintOutputParser`, `TypeScriptOutputParser`, `JestFailureEvidence`, `NpmTool`. Their logs name no examined module, so the step withholds the row before it reads the member. Operator, 2026-12-25: "Member only, pin the limit"; pinned by `redWithoutAnExaminedPopulationIsNoBaselineRed` |
| D3 pytest, mypy and ruff by count | shipped; one gap that fails open (L3-1) | `PythonFailureEvidence`, `StatedCount` |
| D4 Maven tree in other characters, documents | shipped; two new sentences are false (L2-1, L2-2) | `MavenDiscoveryOutputParser`, ADRs `core-build/009`, `011`, `017`, `core-discovery/006`, `runtime-job/015`, specification item 4, Traceability |

Files outside the declared surface, each explained by a deliverable: the new classes `JestFailureEvidence`, `MavenFailureEvidence`, `NpmTool`, `PythonFailureEvidence` and `StatedCount`, `NpmErrorParser` and `TestCounts` (Javadoc), the tests `JestFailureEvidenceTest` and `PythonFailureEvidenceTest`, ADRs `core-build/009`, `011` and `runtime-job/015`, `runtime-job.adoc`. Declared and not touched: `JestOutputParserTest`, `PyprojectOutputParserTest`, `BuildLogParsersTest`; their cases are in the new test classes.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data.

- **Dispatch:** one read-only leaf per landing — reason: 23 lettered conditions over 34 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 two gaps of the orchestrator's spec; layer 2 one condition partly met (accepted), two false claims; layer 3 5 majors, two of which fail open. No blocker, because the step is not live before the assembly supplies its `GateInputs` adapter.
- **Re-read by the orchestrator:** all changed production code, item 4 of the specification, the guide's section and ADR `core-build/017`; for each layer-3 finding the line, and the tool's own source: pytest (`_pytest/config/__init__.py`), npm 11.21.3 (`lib/commands/run.js`, `lib/utils/error-message.js`), Jest (`@jest/reporters`, `jest-validate`). L3-4 was raised to a major and L3-5 confirmed by that; L3-6 was found by the orchestrator.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | 2(e) counts npm's own error lines as a second tool, while the shipped command `npm test --workspace {module}` always ends a red with them | checked | refutes the spec's consistency | `build-systems.json:68`; L3-2 is the consequence |
| L1-2 | 3(a) asks for evidence only of a tool "whose marker is in the log", so a tool that died without a marker is not asked for | checked | refutes | L3-1 is the consequence |
| L1-3 | "Maven prints each failing test on an `[ERROR]` line of its own" | refuted by the run for `failsafe:verify` started alone, handled | refutes | landing message, Hypotheses |

**Layer 1 verdict:** findings — 2 gaps, 1 false premise the run handled.

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | false claim | the specification says that a run that ended early never has the evidence; the code accepts `stopping after N failures` and `Interrupted: N errors during collection` | `03-parsers-and-gates.adoc:105`, `PythonFailureEvidence.STOPPED_AT_A_FAILURE` |
| L2-2 | false claim | the guide says "Two limits remain"; the landing message names four more | `core-build.adoc:1112` |
| L2-3 | minor | the row of the `GateInputs` adapter in `owed-outside.adoc` does not say that the adapter has to pass the cut of the log; `parse(String)` answers as for a whole log, and the registry's `ParseResult` does not carry the member | `owed-outside.adoc` (row "The `GateInputs` adapter"), `BuildLogParsers.result` |
| L2-4 | minor | the pull request says every `true` case is asserted `false` for a cut log; for ESLint and TypeScript one case each is, and `parse(Path)` with a cut log is not tested for the four parsers | test classes of the four parsers |

**Layer 2 verdict:** findings — 2 false claims, 2 minors. That the tests fail at the base is read, not run.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `PythonFailureEvidence.java:120` | a log with an old mypy error and its count line, followed by `ImportError while loading conftest '…'.` (pytest prints neither a banner nor a count line nor `ERROR:` there); the same with `No module named pytest` and with a `-q` run killed by `Fatal Python error` | the member is `true`, the base's mypy error explains the red, and the plan's broken `conftest.py` passes as the base's | **major, fails open**; needs a command that runs two tools, which no shipped template does |
| L3-2 | `NpmTool.java:45` | any red of the shipped module test command `npm test --workspace {module}`: npm ends it with ``npm error Lifecycle script `test` failed with error:`` and further lines | the log counts as one of two tools, the member is always `false`: the old failure is blamed on the plan. A plain `npm test` prints no such lines on npm 7 and later | **major**, fails closed |
| L3-3 | `build-systems.json:92` | any red of the shipped Python quality gate `-m ruff check .`: ruff prints its default format, and the parser reads only `concise` | no located diagnostic at all, and the member is always `false` | **major**, fails closed |
| L3-4 | `JestOutputParser.java:91` | a Jest project with one `test.todo`: `Tests: 1 failed, 1 todo, 5 passed, 7 total` | the count is `Unmeasured`: a red never gets its row, and a passing `module-tests` gate is never stamped fresh ("no measured test execution"). Older than this plan (ADR `core-build/003`, row on the unread `Tests:` line) | **major**, fails closed |
| L3-5 | `JestFailureEvidence.java:45` | a Jest configuration with a deprecated option: `● Deprecation Warning:` | the block counts as a failing test, the member is `false` | minor |
| L3-6 | `JestFailureEvidence.everySuiteIsFiled`, `PythonFailureEvidence.STOPPED_AT_A_FAILURE` | `jest --bail` (`Test Suites: 1 failed, 4 passed, 5 of 12 total`) or `pytest -x`, with an old failing test | the run stopped before the plan's tests ran and still explains the red as the base's | major, **fails open**; needs the option in the project's configuration |

**Layer 3 not shown by reading:** whether a warning the JVM prints without a level lands inside a Maven tree and makes the module unread.

**Layer 3 verdict:** findings — 5 majors (2 fail open), 1 minor. No defect was found in the Maven part, in the count lines of mypy, ruff and pytest, in the summaries of ESLint and `tsc --pretty`, and in the reading of an ordinary dependency tree.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| standing rules R13 | format versions stay 1 | conforms | no schema and no `FORMAT_VERSION` in the diff |
| standing rules R20, `CLAUDE.md` | assertion messages, literals named as contract, no new double, `Optional` returns, `@UtilityClass` | conforms | the new classes and tests |
| standing rules R06 | guides and ADRs amended with the code | conforms | two guides, five ADRs |
| ADR 035 | cited catch lines | conforms | no line of `ChangeLedgerRowStep` moved |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| L2-4 the cut is asserted for one case each | minor | the parser tests |
| the residue of the run named below | minor | landing message |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word of 2026-12-21 covers it.
- Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed: true`. The run counts 10 body findings and handled each; the gate's parser does not count them, as with #1230.
- Sonar: the check of the pull request is green; the run's count of 0 open findings is **not re-verified**.
- The merged head `6ea517fa8` had no full local build, by the operator's word of 2026-12-26 ("Merge on GitHub checks"). After the last commit CodeRabbit reviewed, only `main` was merged.
- The run spent about a day on local gates that `main` outran; its notes on the runbook are for the skill `land-spec`, no work of this epic.

## Residue of the run, dispositioned

- The examined population of ESLint and TypeScript: a design question for the operator, in the resume anchor. ruff and mypy share it: their findings name the source folder, and the label of a Python module comes from its test path.
- Discovery facts recorded before this change are reused until a descriptor, the template or the environment changes: entered in `closing-register.md`. An unread tree recorded as empty needs a project that sets `tokens`, and the next change of a descriptor heals it.
- Two Jest runs in one log, a Jest header with the run time in the file name, coloured `tsc` output, Gradle without the cut, the helper `inputBuilder`: safe side or style, in `closing-register.md`. Gradle without the cut is on the safe side only where the tail holds the block `What went wrong:` of each failed task, which Gradle prints at the end.
- Line 80 of `03-parsers-and-gates.adoc`: owed elsewhere, not touched.
- `JobConfinementComposerTest.aCyclicLinkEndsTheResolution` fails in about 3 of 10 runs on macOS (`JobConfinementComposerTest.java:419-421`, from #1262, PLAN-CL-109 of the closure epic): reported to the operator, not staged here.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1247, `landing` and `plan_marshall_plan_id` stamped
- [x] L3-1 to L3-6, L2-1 to L2-3 staged in PLAN-AR-33 (R22: no staged plan existed)
- [x] `closing-register.md`: the points PLAN-AR-32 carried are marked landed; the residue entered
- [x] `epic.md` narrative reconciled; anchor written
- [x] `queue-view.md` regenerated, message, row and spec archived; the charter WS-06 stays for PLAN-AR-33
