# Landing Analysis: PLAN-AR-35 — A gate is judged by the command that ran

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1333 (merge `4b2c0ac2b9b127bcb8bb427db331462c95fab55d`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-29 from the inbox message `rb-ar-35-a-gate-is-judged-by-the-command-that-ran-001.md` (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1333 is `merged` at `4b2c0ac2b`; 31 files, +1280/-161. The run reports 4 of 4 deliverables, and the reading agrees: every lettered condition traces to code or a document, and each that asks for a test to one that can fail.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The scope decides only for the build system that ran | shipped | `ChangeLedgerRowStep.populationProblem`, `BuildOutputParser.buildSystem`, `FootprintLabels.isCommandScoped`; four step tests, 1(d) a pin |
| D2 A chain that stopped is no evidence | shipped, stricter | new class `NpmCommandChain`, asked by `NpmTool.readsTheWholeRun`; every difference takes evidence away |
| D3 Console output and warnings of Jest are no failure | shipped | `JestFailureEvidence.isOutput`, asked by `JestOutputParser` |
| D4 The documents | shipped | specification 03, four guides, ADRs `core-build/003`, `017`, `019`, `core-discovery/014`, `doc/adr/035` |

A second pull request of the run, #1331 (`e2f091888`), repaired `main` first (the verb `prepare`), by the operator's decision.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write — reason: a new rule over free text of npm and 31 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 three minors; layer 2 one minor; layer 3 two majors, both older than this plan and both named in the run's residue, three minors, one info.
- **Re-read by the orchestrator:** both majors, the chain rule, the Jest parser with its evidence class, the step, item 4 of the specification and the limits of the guide, each at its lines.

### Layer 1 — Specified

| Finding | Severity | Claim | Verdict | Evidence |
|---------|----------|-------|---------|----------|
| L1-1 | minor | 2(a) as written did not say that the links in front of the last one ended well (`a \|\| b && jest`); the run resolved it stricter | checked, refutes | `NpmCommandChain.leavesNothingOut` |
| L1-2 | minor | "deliverables 1 and 2 only take rows away" contradicts 1(a): a log that is asked again can add a row where a label matches by chance; the ADR names the exception | checked, refutes | ADR `core-build/019`, amendment |
| L1-3 | minor | item 4 of _Gate Honesty Verification_ does not name what else takes the evidence away (`;`, `\|`, `\|\|`, `&`, a redirection in front of the last link) | checked, refutes | `NpmCommandChain.java:129-138` |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor | the guide says which gates claim no tests and does not name `e2e`; it follows the code, the specification has moved since #1339 | `core-build.adoc:746` |

No file of the diff is unexplained, and no claim of the run is refuted by it.

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 (older) | major | `JestOutputParser.PendingFailState.observeBodyLine` | `FAIL src/a.test.js`, then `● Console`, then `● Test suite failed to run`, `Tests: 0 total`, on the plan and on the base with different causes | the first block sets `sawExecutedTest`, so the suite that never ran counts as examined; the fingerprints match by the title, and the plan's own breakage is recorded as `baseline_red` |
| L3-2 (older, since #1339 a difference to the specification) | major | `BuildLogParsers.TEST_VERBS` | a gate `e2e` with a test filter, or without any test | it is not asked for its tests and can be stamped fresh. No shipped template declares the verb, so it needs an enrolled one |
| L3-3 | minor | `NpmCommandChain`, guide and ADR `core-build/017` | `lint` = `eslint .` with `postlint` = `tsc --noEmit`, ESLint red on the base | the post script never ran and no line says so; the named limits speak of `pretest` and `prelint` alone |
| L3-4 | minor | `JestOutputParser` | a test that prints `PASS api/x.test.js` or a `Tests:` line to the console | the line is read as the report's |
| L3-5 | minor | `JestOutputParser.extractBlocks` | console output with a line that starts with `●` | a passing run reads as red; fails closed |
| L3-6 | info | `NpmTool.readsTheWholeRun` | a line over the length bound | the uncut text reaches the patterns; cutting it would hide a `&&` |

**Not shown by reading:** that the logs were recorded with the versions named, and that Jest prints the console block in front of `Test suite failed to run`. The recorded fixtures of the plan show the block directly below the header.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `CLAUDE.md` | assertion messages, cited lines of ADR 035, no new double, no dependency | conforms | the diff; six rows of ADR 035 match the code |
| R06, R13 | guides and ADRs in the same pull request, no format change | conforms | the diff |

## Minors kept here (no deliverable)

L1-1, L1-2, L3-4, L3-5. L1-3 and L3-3 are sentences in documents and go along with PLAN-AR-37 deliverable 4.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word covers it.
- Review gate re-read on 2026-12-29: 0 unresolved threads, 1 body finding, as the run says. The gate counts it as not handled because it was asked without the run's disposition; the progress file records it as `675b6c807`.
- CI of the pull request and the three workflow runs of the merge commit on `main` are green. `sonar_open_new_issues=0` is **not re-verified**; the check of the pull request is green.
- `main` broke a second time during the run, by the documentation pull request #1335 (`TimeGroupSpecificationTest`, repaired by #1337): the second case for PLAN-AR-36.

## Residue of the run, dispositioned

- **`e2e`** (L3-2): PLAN-CL-122 deliverable 4(d) of the closure epic carries it.
- **`● Console` counted as an executed test** (L3-1): PLAN-AR-37 deliverable 4.
- **`AI_AGENT` set, Jest's agent reporter:** no suite header, so the population is unknown and the gate withheld; fails closed. Recommended for acceptance.
- **`● Multiple configurations found:` and the console form of Jest up to 24:** a run that is read as red; fails closed. Recommended for acceptance.
- **What the chain rule does not see:** named in the guide and the ADR; `post…` scripts join the list (PLAN-AR-37 deliverable 4).

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1333, `landing` and `plan_marshall_plan_id` stamped
- [x] The Open Defect of PLAN-AR-33 closed and moved to `history.md`
- [x] PLAN-AR-37 staged; PLAN-AR-36 grounded again
- [x] `closing-register.md` and `epic.md` reconciled, anchor written, view regenerated, message, row and spec archived
