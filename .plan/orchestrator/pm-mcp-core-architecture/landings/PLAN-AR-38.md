# Landing Analysis: PLAN-AR-38 — A gate may consist of several jobs

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1392 (merge `d45e243a6cd4b8b26f11c6d15d1bec2617fc4821`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2027-01-02 from the plan's inbox message (a runbook-lane run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1392 is `merged` at `d45e243a6`; 56 files, +1797/-435. The run reports 5 of 6 deliverables and says that one clause of condition 5 is not met. The reading finds D1, D2 and D6 built and D3, D4 and D5 built with gaps.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A row names its build system | shipped | record, codec, schema with its pin; ADR `core-store/186` |
| D2 Each run is judged by its part | shipped; L3-3 | `ChangeLedgerRowStep.java:452-494` |
| D3 The gate reads the rows together | shipped; L3-1, L2-1 | `FreshnessGate.java:305-399` |
| D4 The workflow reads the rows the same way | partly: another rule for the tree, L3-2 | `GateRows.java:126` |
| D5 One function names the jobs, and the documents | partly: L2-2 to L2-6 | `GateJobs.jobs`; the corrections of 5(d) are made |
| D6 Every red of ruff has a located finding | shipped; L3-4 | `PyprojectOutputParser`, four recorded logs |

**The clause not met** ("no assertion changed"): the spec contradicted itself. Deliverables 2(a) and 3(a) ask for new answers over one build system too, so tests had to change. The new answer is right where modules are required. Accepted. The run should have asked before the merge, as its spec says; it reported the point instead.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no write — reason: a gate rewritten over three modules, where a false green is the risk.
- **Verdict:** layer 1 one contradiction and two gaps; layer 2 no missing deliverable, false statements, one test that cannot fail; layer 3 two majors, both regressions of this plan. No blocker, because no production code calls either reader yet.
- **Re-read by the orchestrator** at `2db5405a4`: `FreshnessGate`, `GateRows` at both commits, `GateJobs`, the population and scope checks of `ChangeLedgerRowStep`, the title check of the parser.

### Layer 1 — Specified

| Finding | Severity | Claim | Evidence |
|---------|----------|-------|----------|
| L1-1 | minor | condition 5 cannot hold beside deliverables 2(a) and 3(a), and the spec does not name ADR `core-build/023`, which 3 replaces | spec |
| L1-2 | major, with L3-1 | the spec does not say what a red run of one module does to a green whole tree | deliverable 3(b) |
| L1-3 | minor, with L3-3 | nor what a filter does to a run without a module in the footprint | deliverable 2(a) |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor | the verdict names the first missing build system alone, no gate, and mixes the modules of two gates | `FreshnessGate.java:274` |
| L2-2 | minor (false claim) | the Javadoc of the gate still states the latest row per notation | `FreshnessGate.java:44` |
| L2-3 | minor (false claim) | item 2 of _Gate Honesty Verification_ contradicts the sentence after it; another one is garbled | `03-parsers-and-gates.adoc:169,172` |
| L2-4 | minor (false claim) | ADR 023 states the replaced rule and names a test that is gone | ADR `core-build/023:20,26,36,43` |
| L2-5 | minor (false claim) | ADR `runtime-job/033`, its citation and the traceability still say "the latest row of the gate" | lines 39 and 69 |
| L2-6 | minor (false claim) | the Javadoc of `owesRow` says "no required module", the code "any" | `DeliverableBuildFate.java:202` |
| L2-7 | minor (false claim) | the message names one changed assertion; three tests of `ChangeLedgerRowStepTest` were turned round as well and four cases dropped, as 2(a) requires | the diff |
| L2-8 | minor (cannot fail) | no test fails without the change in `JestOutputParser` | `:256` |
| L2-9 | minor | no gate test mixes a green row with a proof; an unused parameter stayed | `FreshnessGateTest`, `ChangeLedgerRowStepTest:2996` |

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 | major, regression | `FreshnessGate.java:394`, `GateRows.java:133` | the whole tree is required; rows: green whole tree, then red of module A, both at the live tree | `fresh`. Before, `last_build_failed` |
| L3-2 | major, regression | `GateRows.java:126` | a proof at tree T, then a failed row with another or an unmeasured tree; the run is at T | the failed step is not charged and the fate is green. The gate itself answers `last_build_failed` |
| L3-3 | minor | `ChangeLedgerRowStep.java:548` | the footprint holds npm modules alone; `maven:verify` with `-DskipTests` | a row of Maven's whole tree although no test ran |
| L3-4 | minor | `PyprojectOutputParser.isRuffTitleToken` | `src/app.py:3:5: warning: …` of another tool, a line of pytest's traceback | a finding of ruff that is none |
| L3-5 | info | `FreshnessGate.java:386` | a required `ci_check:<name>` | never fresh; no code here writes such a row |

**Not shown by reading:** the builds, that a test failed at the merge base, and whether the Jest fixture is a recording.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| spec, Standing Constraints | ask before merging an unmet condition | deviates | the message says so |
| R14 | specification, ADR, Javadoc and test together | deviates | L2-2 to L2-6 |
| R11, R13 | ADR numbers; format version stays 1 | conforms | 026, 186; the pin |
| R10 | no test reads the specification | conforms | the diff |

## Minors kept here (no deliverable)

L1-1, L2-7, L3-5. Everything else is PLAN-AR-42.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version`; the operator's word covers both.
- The checks of the pull request are green. The review gate read again shows 0 open threads; its five body findings are disposed in the message.
- `SubprocessJobRunnerTest.parserReceivesTheCutFact` failed once under load and passed on rerun; not this plan's.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1392, `landing` and `plan_marshall_plan_id` stamped
- [x] PLAN-AR-42 staged with four deliverables; PLAN-AR-40 waits for it
- [x] The Open Defect of the gate over two build systems closed and moved to `history.md`
- [x] `closing-register.md`, `epic.md` and WS-06 reconciled, anchor written, view regenerated, message, row and spec archived
