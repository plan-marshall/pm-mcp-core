# Landing Analysis: PLAN-AR-33 — The shipped npm and Python gates give the evidence, and a run that broke off gives none

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1308 (merge `9b1dc6f8f8733b938250aac8f84c94192b2782c6`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-28 from the inbox message `rb-ar-33-failure-evidence-of-the-shipped-npm-and-python-gates-001.md` (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1308 is `merged` at `9b1dc6f8f`; 39 files, +1768/-106. The run reports `deliverables_done=7` of 7. By reading, 36 of the 37 lettered conditions are met; 5(d) is met by half.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A run that broke off gives no evidence | shipped | `PythonFailureEvidence.UNCOUNTED`, `STOPPED_AT_A_FAILURE`; `JestFailureEvidence.everySuiteRan` |
| D2 A red of the shipped npm module test keeps its evidence | shipped | new `NpmScriptFailure`, `NpmTool.isExplainedFor`, the `todo` part of the summary |
| D3 The shipped Python quality gate prints what the parser reads | shipped | `build-systems.json`, `--output-format=concise` |
| D4 The documents say what the evidence covers | shipped | the six ways the spec names are listed; the sentence around them is false (L2-3) |
| D5 The scope of the command decides for a gate without tests | shipped, with a major | `FootprintLabels.isCommandScoped` and `evaluateCommandScope`; 5(d) stands in the ADR and not in the guide (L2-1); L3-1 |
| D6 A clean ruff or mypy run is a success | shipped | `PyprojectOutputParser.hasCleanCheck`, stricter than 6(c) asks, on the safe side |
| D7 Small open points | shipped | the premise of 7(e) was false: `ci:checks` is a wait key; the Javadoc says so |

Outside the declared surface, each named by the run: `NpmScriptFailure.java` (new), `CutLogFileTest.java` (new), `NpmErrorParser.java`, `GradleFailureEvidenceTest.java`, `pyproject-mypy-clean.txt`, ADR `core-build/011`. Declared and not touched: `PopulationCheck.java` and its test, `GradleOutputParserTest.java`, `BuildLogParsersTest.java`.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data.

- **Dispatch:** one read-only leaf per landing — reason: 37 lettered conditions over 39 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 one contradiction in the orchestrator's spec; layer 2 one condition met by half, false sentences and one untested half; layer 3 three majors, one of them older than the plan.
- **Re-read by the orchestrator:** all changed production code, and each major of the leaf at its line. That the tests failed at the base is the run's claim and was not re-run.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | 5(f) asks the adapter for the modules of the build system whose command ran, 5(b) and 5(g) for a footprint that mixes build systems | checked | refutes | both cannot hold; the row of `owed-outside.adoc` asks for both, and the step was never told whose command ran (L3-1) |
| L1-2 | 7(e): `ci:checks` is no wait key | checked | refutes | Timeouts & Budgets § Job Budgets names it as an example, and `BUDGET_KEY_PATTERN` accepts it |

**Layer 1 verdict:** findings — one contradiction, one false premise the run handled.

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | Done-when met by half | 5(d) asks the ADR and the guide for the limit of a project's own `lint` script; the guide does not name it | `core-build.adoc` § The scope of the command |
| L2-2 | minor | 5(a) "neither for nor against": no test has a log that names the footprint module under a command scoped elsewhere | `ChangeLedgerRowStepTest.uncoveredQualityGates` |
| L2-3 | false claim | "the six known ways"; the same guide states a seventh, a finding a Maven plugin prints at `[INFO]` only | `core-build.adoc:1229` and 1128 |
| L2-4 | minor | the paragraph on the labels stands below the new heading on the scope of the command, which uses no label | `core-build.adoc:749` |
| L2-5 | false claim | the run's own: `npm notice run …` is called a form no run here has shown; npm 12.2.3 printed it on 2026-12-27 | `core-build.adoc:1219`, `NpmScriptFailure.java:85`, `JestFailureEvidenceTest.java:219` |
| L2-6 | minor | `runtime-job.adoc` does not name the rule of the command's scope; `core-buildsystem.adoc` dates ruff's default format to 0.5, which no run shows | `runtime-job.adoc:844`, `core-buildsystem.adoc:80` |

**Layer 2 verdict:** findings — one half condition, two false claims, three minors.

### Layer 3 — Correct

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L3-1 | major, fails open, new | the scope decides by the family of the footprint and not by the command: a passing `maven:quality-gate` over a plan that touched npm modules alone stamps a fresh `quality-gate` row, and nothing looked at them. The rows carry no build system, so the freshness gate accepts it. No production adapter exists yet | `ChangeLedgerRowStep.populationProblem` |
| L3-2 | major, fails open, new for this gate | `eslint . && tsc --noEmit`: an ESLint error of the base stops the chain, the log is complete, and the red is `baseline_red` although `tsc` never ran. `jest && tsc` under `module-tests` is new too. `pm-mcp-clients` has such scripts (`eslint . && stylelint …`) | `NpmTool.isMarkedByAnother`, `FootprintLabels.evaluateCommandScope` |
| L3-3 | major, fails closed, older than the plan | a passing Jest run with a `● Console` or a warning block files an error, so its status is a failure and the job never succeeds. That Jest prints the block for a passing suite is known of the tool and not recorded here | `JestOutputParser.parseStripped`, `Blocks.add` |

**Layer 3 verdict:** three majors, staged as PLAN-AR-35.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| standing rules R13 | format versions stay 1 | conforms | no schema in the diff |
| standing rules R20, `CLAUDE.md` | assertion messages, no new double | conforms | no `pom.xml`, no new double |
| `CLAUDE.md` | generated test data | deviates, minor | literal module paths in `FootprintLabelsTest.footprints` |
| standing rules R06 | guides amended with the code | deviates, minor | L2-6 |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word of 2026-12-13 covers it.
- Review gate re-read on 2026-12-28: 0 unresolved threads, 9 body findings, as the run says. The gate counts none as handled because it was asked without the run's dispositions; the run's progress file records 9 of 9 and `merge_allowed: true`.
- The checks of the pull request, SonarCloud among them, are green. The run's count of 0 open Sonar findings is **not re-verified**.
- #1308 and #1323 (PLAN-KIT-15) merged as one queue group; their runs on `main` stand at `92e3b0558`.
- No related pull request in another repository.
- The answer of a deny-list to a review finding was extended three times before the rule was turned round (6(c)); the other lessons for `land-spec` are in the archived message.

## Residue of the run, dispositioned

- **The false sentence on `npm notice run`:** PLAN-AR-35 deliverable 4(d).
- **One script that runs Jest and then an unknown tool:** PLAN-AR-35 deliverable 2, as far as npm prints the command line.
- **Pytest's passing summary beside a tool that never started in a chained command:** older than the plan; the job needs exit `0`, so only a chain that ignores the failure (`;`) reaches it. Recommended for acceptance in `closing-register.md`.
- **`CreateScopeMovedDocumentsTest` on macOS:** `pm-workflow`, #1263, closure epic; reported to the operator.
- **`DiagnosticCollectorRedactionTest`** passed its bound of 120 s twice on the loaded machine and was green in every full build; nothing to do.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1308, `landing` and `plan_marshall_plan_id` stamped
- [x] Three majors, the half condition and the false claims: staged as PLAN-AR-35 with the two of PLAN-AR-34 (R22 point 3b)
- [x] `closing-register.md`: what PLAN-AR-33 carried is marked landed; the residue entered
- [x] `epic.md` narrative reconciled; anchor written
- [x] `queue-view.md` regenerated, message, row and spec archived; the charter WS-06 stays for PLAN-AR-35
