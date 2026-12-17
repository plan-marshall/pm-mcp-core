# PLAN-CL-72 landing — question continuation, resume gate and inline settings

epic: pm-mcp-core-closure
workstream: WS-04
pr: #1015

PR #1015, merge commit `2ba1b8d76` (squash through the merge queue). Lane plan id: `rb-cl-72-question-continuation-resume-gate-and-inline-settings`. Six deliverables, four reported
met (`deliverables_done=4`); D2 and D3 "not met as written". Review gate re-read: 0 unresolved threads, `merge_allowed` true (matches). Sonar: lane 0 open, gate OK, 83.3% new-code
coverage at `a3391d0a6`; the read is `undecidable` (merged PR) with `analysis_revision` `a3391d0a6`, the lane's revision: **not re-verified**. The message was `complete: false`
(`total_tokens`, `plugin_version`), the R09 recurrence.

Analysis: one read-only level-3 leaf, then the orchestrator re-read the main findings at the merge commit (`LaunchComposer:283-304`, `:398-402`; `TaskProtocol:88,381`; no production
caller of `restartSweep`, `checkResume`, `afterBudget` or `resumeUnacknowledged`; the register's row count).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 resume gate | shipped-partial | the library half is built and tested (`ResumeGate`, `TaskProtocol.checkResume`, `restartSweep`); nothing in production calls the gate, the sweep or `afterBudget`, so "a resume continues in a new generation" has no runtime start |
| D2 the five behaviours | **not met as written** (lane: same) | hold time outside the worker budget is built and tested; acknowledgement, token budget while holding, restart sweep and usage-marked continuation are unit pieces with no caller |
| D3 scenario matrix | **not met as written** | no scenario in `SupervisorScenarioTest` or a successor; the matrix cannot be built in this repository: `pm-workflow` and `pm-runtime` may not depend on each other and the `tests` jars are the assembly's. The spec did not say so (layer 1) |
| D4 inline settings | shipped-as-specified | validator, `HeadlessBlock`, `LaunchComposer` merge and tests trace (leaf, re-read) |
| D5 register | shipped-modified | the lane recounts 208 rows; the merged file holds 210 (1050 cell lines against 1060 before) — two rows may have come from `main` after the count; removed rows are duplicates of kept ones, the three refuted rows are now pointers (minor) |
| D6 register | shipped-as-specified | tails that read "none" name the closed package; `forgejo-provider` as a Waits-on value is no index package |

Surface delta: 40 realized, 32 declared, 21 undeclared, 13 untouched. The lane says pre-commit rewrote unrelated files in the pm-core and pm-runtime catalogue, config, provider and
store tests; the diff has no such files — the only gate rewrite is the `HEADLESS` set re-wrap in `ProfileValidator:241-244` (a narrative claim not borne out, info).

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 40 files.
- **Verdict:** layer 1 findings (1 major, 1 minor); layer 2 findings (3 majors, minors); layer 3 findings (2 majors, 3 minors); 0 blockers.

### Layer 1 — Specified

The D1(b), D2 and D3 premise (end-to-end scenario matrix; `pm-runtime` hands in values and starts the resumed generation; a `worker/` startup scan) needs the gate, the task protocol
and the supervisor in one test, which the dependency rules forbid here. The spec's "Waits outside this epic: none" sits beside it. **major, refutes** (leaf, confirmed against
CLAUDE.md § Generator Artifacts).

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| the gate, the sweep, `afterBudget` and `resumeUnacknowledged` have no production caller (re-read: none) | checked, refutes |
| the register at the merge commit has no row for the unbuilt scenario matrix, although the landing says it is documented there (re-read: no match for `SupervisorScenarioTest`, `scenario matrix` or `end-to-end`) | checked, refutes — **placed** (CL-46 D6 (4)) |
| the "last offered ask is kept per state entry" clause is a count, not a kept ask; no test for "kept" | checked, minor |
| test literals `'1.5.0'`, `'a'.repeat(64)` etc. without a contract comment | deviates, minor |

### Layer 3 — Correct

| Defect | File:line | Trigger and effect | Severity |
|--------|-----------|--------------------|----------|
| delivered answers live in process-local maps; `resumable()` offers a SUSPENDED task only while `answers` holds it | `TaskProtocol.java:88-98, :381` | the operator answers, the runtime restarts: the answer is lost, the suspension stays SUSPENDED; `restartSweep` closes it only on a gate refusal and only when facts are supplied | major (re-read; the lane names the limit, the stuck tasks are the effect) — **placed** (CL-46 D6 (1)) |
| the relay's job token reaches the argument vector of an inline-settings profile with FILE delivery | `LaunchComposer.java:283, :293, :398-402`; env `PM_MCP_JOB_TOKEN` at `:304` (re-read) | the token FILE delivery keeps out of argv is on the process command line; the relay is configured twice | major — **placed** (CL-79 D7). Exploitability (socket mode, token scope) not read |
| the carried answer is keyed by scope and role only; `nextAnswers` is not pruned by `endScope` | `TaskProtocol.java:95, :286, :1161-1180` | a consultation task sorts first and takes another task's answer; ended-scope entries leak | minor — **placed** (CL-46 D6 (2)) |
| fail-open on unknown facts; `wait()` offers a resume without the gate | `ResumeGate.java:120-128`, `TaskProtocol.java:356-358` | the gate is advisory | minor — **placed** (CL-46 D6 (3)) |
| `{{provider}}` falls back to the whole model string without a `/` | `LaunchComposer.java:398` | `gpt-5` becomes the provider key; ADR `runtime-launch/016` records it | minor |
| budget pause stays unbounded after `answerDelivered` for a hung worker unless the acknowledgement deadline is configured | `SupervisorCalls.java:282-286` | not run | info |

### Conformance

Dependency rules, `package-info`, `@Builder`, EasyMock, no AAA comments, ADRs (`core-profile/028`, `runtime-launch/016`, `runtime-worker/039`, `workflow-question/004` and `005`): conforms.
Test literals: deviates (minor). Logging (no new record, a refused resume logs nothing) and the assertion-message scan: not_shown_by_reading.

## Minors kept here

The `{{provider}}` fallback, the "kept" clause, the literal comments, the 210-versus-208 count, the unbounded pause for a hung worker, and the no-log refused resume stay in this record.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`. The lane's builds were `in_process_fallback` (base-run evidence for `pm-runtime` is a compile failure on the older fixture signature). 16,924
local tests, CI and review claims are not visible in a diff.

## Routing and Merge Behavior

`review-gate`: 0 unresolved, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: 2ba1b8d76…`. Sonar: see above.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1015`; `landing` `landings/PLAN-CL-72.md`; `plan_marshall_plan_id` `rb-cl-72-question-continuation-resume-gate-and-inline-settings`
- [x] answers, carried-answer key, gate and register row placed in PLAN-CL-46 D6; token defect placed in PLAN-CL-79 D7
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

The end-to-end scenario matrix is the assembly's (recorded as the register row of CL-46 D6 (4)); the production callers of the gate, sweep and `afterBudget`, the assembly transport and
the operator-host measurements stay in the owed-outside register.
