# Landing Analysis: PLAN-AR-42 — A red run ends an older green

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1399 (merge `2d1f599e2`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2027-01-02 from the plan's inbox message (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1399 is `merged` at `2d1f599e2`; 35 files, +1446/-346. The run reports 4 of 4 deliverables. The reading finds them built, with three clauses short: one early end is not read (deliverable 2), one Javadoc sentence is still wrong (4(e)), and one test shows less than condition 1 asks for.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A later red ends an older green | shipped; L2-4, L2-5 | `FreshnessGate.coveringRows`, `GateRows.latestRows`, `FreshnessVerdict.MissingJob` |
| D2 A row of the whole tree needs a whole run | shipped; L3-2 | `ChangeLedgerRowStep.java:476-580`, `ParsedBuild.mayHaveStoppedEarly` |
| D3 Only rows of ruff are read as ruff's | shipped, also for mypy | `PyprojectOutputParser.java:107,496` |
| D4 The documents and two tests | shipped; L2-1 to L2-3 | ADR `core-build/019`, `020`, `023`, `026`, `runtime-job/033` |

Both majors of PLAN-AR-38 (L3-1, L3-2) are repaired, and no sequence of rows was found that answers fresh with an unsettled red.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no write — reason: the gate of two landings in a row, where a false green is the risk.
- **Verdict:** layer 1 one open point; layer 2 three false statements and two weak tests; layer 3 one major that is older and a documented decision, two minors. No blocker. No production code here calls the gate, the step or the sweep yet.
- **Re-read by the orchestrator** at `2d1f599e2`: `ChangeLedgerRowStep`, `coveringRows`, the sentence of `VerifySweepVerdict`, `PythonFailureEvidence`, the three specification places, ADR `core-build/019`.

### Layer 1 — Specified

| Finding | Severity | Claim | Evidence |
|---------|----------|-------|----------|
| L1-1 | info | the title of deliverable 2 is wider than its text, which leaves L3-1 open; 1(a) does not say whether several later rows together settle a red. The run asks for a single one, which fails closed | spec |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor (false claim) | such a red run "gets no row of the whole tree but a failed row"; the failed row names no module, so it is one of the whole tree | `03-parsers-and-gates.adoc:169` |
| L2-2 | minor (false claim) | two specifications still say that a passing row of the same tree is fresh, and one sentence leaves out "green" | `05-git-commit-and-push.adoc:110`, `06-reusable-sub-workflows.adoc:288`, `03-parsers-and-gates.adoc:172` |
| L2-3 | minor (false claim) | "a green row of one module leaves the proof as it is"; behind a red of that module the green row of another tree ends it | `VerifySweepVerdict.java:222` |
| L2-4 | minor | the common table of both readers works out the workflow's answer in the test itself | `GateRowsTest.java:238` |
| L2-5 | minor | no test has the proof of one module behind a green whole tree without a red between them | `FreshnessGateTest` |

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 | major, older, decided in ADR `core-build/019` and pinned by a test | `ChangeLedgerRowStep.java:476` | an old failure in module A of the footprint; Maven stops there and lists B as `SKIPPED` | a `baseline_red` row of the whole tree although B was never built |
| L3-2 | minor, older | `PythonFailureEvidence.java:63` | a red of mypy that ends with `(errors prevented further checking)`, no Python module in the footprint | a proof although mypy checked nothing else |
| L3-3 | minor, older, a limit ADR 019 names | `TestScopeDivergence.Selection` | a green `verify -rf :x` over a footprint without a Maven module | a row of the whole tree; no row of `owed-outside.adoc` tells the adapter |
| L3-4 | info | `PyprojectOutputParser` | a ruff line quoted in pytest's captured output | a finding of ruff that is none |

**L3-1 is accepted** (orchestrator, 75): the first honesty check asks for the modules of the footprint and not for every module, the base stopped at the same module and can say nothing about B either, and withholding the proof would leave a project with an old red and a stopped reactor without any way to a fresh gate. The operator can overrule it.

**Not shown by reading:** the builds, that 20 test cases failed at the merge base, and the output forms of mypy and Maven 4, which rest on knowledge of the tools.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| R14 | specification, ADR, Javadoc and test together | deviates | L2-1 to L2-3 |
| R11 | ADR numbers | conforms | no new ADR |
| R10 | no test reads the specification | conforms | the diff |
| First Instruction | files beyond the surface are named | conforms | the message lists them |

## Minors kept here (no deliverable)

L1-1, L3-1, L3-4; and of the message's residue: the rows of scoped runs, which wait for the adapter; the path that starts like a quoted line; Gradle without a proof; `latestGateRow`. All but L3-1 and L3-4 fail closed.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word covers it.
- The checks of the pull request are green. The review gate read again shows 0 open threads; its three body findings are disposed in the message.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1399, `landing` and `plan_marshall_plan_id` stamped
- [x] PLAN-AR-40 takes L2-1 to L2-5, L3-2 and L3-3 as its sixth deliverable
- [x] The Open Defect closed and moved to `history.md`
- [x] `closing-register.md`, `epic.md` and WS-06 reconciled, anchor written, view regenerated, message, row and spec archived
