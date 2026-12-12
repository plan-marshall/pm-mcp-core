# Landing Analysis: PLAN-CL-45 — The task-envelope-execution and task-diff-record packages

epic: pm-mcp-core-closure
workstream: WS-08
pr: #857 (merge commit `ccff09554`)

> Landing record, written by `analyze` on 2026-12-12 from the inbox message `rb-cl-45-task-envelope-and-diff-packages-001.md`
> (revision 0) after the claims were checked against git, the CI abstraction and the merged files. A documentation-only change.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the package `task-envelope-execution` | shipped-modified | `doc/plans/task-envelope-execution.adoc`; tasks 1–5 reproduce the specification (Task Record, envelope entity unit, early ends and the four-valued `yield_reason`, return evaluation, per-task allocation); three completeness gaps below |
| D2 — the package `task-diff-record` | shipped-modified | `doc/plans/task-diff-record.adoc`; tasks 1–5; the four open points are named, not filled; one internal scope contradiction below |
| D3 — the index rows, the waits of three siblings, Traceability | shipped-as-specified | `doc/plans/README.adoc:228-238` (both rows `open`, Milestone 9, own-calls waits cell replaced and still blocked); `worker-activity`, `question-continuation` and `re-planning` waits changed, three siblings read and left; `doc/Traceability.adoc:727-728` (PM-WF-14 remainder) |

Surface delta (`landing-check`, declared 15 / realized 4): `clean` — nothing outside the declaration was touched; the 11
declared-but-untouched files are specifications and sibling packages the plan read and left, as its Done-when allowed.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no link verification, no write. The
orchestrator re-read at `ccff09554`: `doc/plans/README.adoc:228-238`, `task-diff-record.adoc:19-23,36`,
`task-envelope-execution.adoc:16-18,21` and the `infeasible` occurrences in the specification. Points not re-read are
unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: the package text was compared with the specification it cites.
- **Verdict:** layer 1 findings (4 minor); layer 2 findings (4 minor); layer 3 findings (1 minor).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | "`task-diff-record` waits only on `task-envelope-execution`" | checked | refutes | task 3 sends the re-run through the build-job path that the Milestone 6 package `build-parsers-and-gate-honesty` governs (README `:264-268`, open); the waits cell does not name it. It orders no work today |
| L1-2 | the packer's wiring into `plan.describe-tasks` is no one's wait | checked | refutes | owed by `PLAN-CL-44` Deliverable 3, which has no index row; `Traceability.adoc:724-727` still lists it "not implemented yet"; the package names it only under "Left out" |
| L1-3 | the roadmap "reads as quoted" | checked | refutes | the italic quotation drops "of Milestone 7" and stops at "task questions" without an ellipsis |
| L1-4 | the specification states every task of both packages | checked | confirms | `03-q-gate-and-execute.adoc:223-227`, `model-work/06:85-95`, `store-schemas/04:169-172`, `store-schemas/06` |
| L1-5 | the four-valued `yield_reason` agrees across sources | checked | confirms | `03:226`, `model-work/06:91`, `metrics.schema.json:61`, `MetricsRow.YieldReason` |
| L1-6 | two Milestone 4 rows now wait on a Milestone 9 package | checked | none | prescribed by the spec; under Project Setup a package is ready only when everything it waits on is done, so Milestone 4 work can be held behind Milestone 9 |

**Layer 1 verdict:** findings — 3 refuting. Verdict persistence is skipped: the spec moves to `plans/archive/` in this act.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `task-envelope-execution.adoc:15-18` | the package's own Done-when | none | checked |
| D2 | `task-diff-record.adoc:15-23` | the package's own Done-when | none | checked |
| D3 | `README.adoc:228-238`, `Traceability.adoc:727-728` | link and anchor existence | none | checked |

- **L2-1 (minor):** the specification's `infeasible` exit has no task. `model-work/06:91` counts `infeasible:TASK-i` among the four exits that end the entity, yet no package task states what it does to the entity, though the Done-when tests "an infeasible task stopping only its transitive dependents". The spec asked for gaps to be named; this one is not (`task-envelope-execution.adoc:17`).
- **L2-2 (minor):** completeness of single statements: task 2 omits the continuation fallback of `entity-units`, task 3 the "where the task does not continue" qualifier, task 4 the pause rule of item 1. The "adds no behaviour" condition holds.
- **L2-3 (minor):** `task-diff-record` contradicts itself: task 5 and the Done-when (`:36`) have the unplanned changes "listed" in the PR body, the landing record and the retrospective, while "Left out" (`:23`) excludes "the pull-request section and the landing record that list the unplanned changes (the finalize packages)". The spec's D2 Done-when asks only "accepted, recorded unplanned".
- **L2-4 (minor):** protected-path handling is not delineated against `commit-boundary`: task 2 raises `footprint_violation` at submit, while Phase Workflows § Protected Paths puts the operator accept/refuse decision at the commit check, owned by `doc/plans/commit-boundary.adoc`; the tests cover only "outside the worktree".

**Layer 2 verdict:** findings — 4 minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `doc/Traceability.adoc:727` | a reader of the PM-IMPL-7 or PM-WF-11 row | the Task Diff Record's own trace rows carry no pointer to `task-diff-record`; the spec required only PM-WF-14 | minor |

**Layer 3 not shown by reading:** the build gate, `asciidoc verify-links` 23/23, and the Sonar state — the lane reports the final
docs-only head was never analysed by Sonar and the merge rested on the operator's selection.

**Layer 3 verdict:** findings — 1 minor; not shown by reading — 1.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Work Packages | package files hold tasks only; status, milestone, dependencies in the index | conforms | `task-envelope-execution.adoc:9`, `task-diff-record.adoc:9` |
| CLAUDE.md § Project | links relative, also into the documentation | conforms | every link target exists in the merge tree |
| CLAUDE.md § Project | a plan changes spec, watch and traceability here, no documentation-repo PR | conforms | only this repository changed |
| CLAUDE.md § Dependency Rules | no code, schema, POM, ADR | conforms | `git diff --stat` lists four documentation files |
| CLAUDE.md § Git Workflow | commits end with the plan-marshall trailer | conforms | the merge commit |
| CLAUDE.md § Build | `verify -Ppre-commit` green; Sonar `0` | not_shown_by_reading | run results |

## Minors kept here (no deliverable)

L1-1 to L1-3, L1-6, L2-1 to L2-4, L3-1. Per the `default` plan profile minors stay in this record. L1-1, L1-2 and L2-1 name
missing waits and a missing task in the two new packages; they are entered as Watches because later plans (CL-44, CL-46 to CL-48)
read these packages.

## Metrics and Anomalies

- Tokens: `unknown` (unobserved, not zero). Model `deepseek-v4.1-flash/high` on `opencode`; `plugin_version` and `sonar_open_new_issues` are `unknown`, so the landing is `complete: false` on three keys.
- Anomalies: the base was merged twice (`08aaecb8a`, then `378f42a3a`) and the lane's reach rule was applied; a documentation-only change, so the CI build was skipped.

## Routing and Merge Behavior

- Review: `review-gate --pr-number 857 --required-reviewer coderabbit` at 2026-12-12: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing. `review_body_findings_handled` **not re-verified**.
- CI/merge: `ci pr view` reads `merged`; `ccff09554` is on `origin/main`.
- Sonar: the landing carries `sonar_open_new_issues=unknown` (a failed read, not a zero); not re-read — a documentation-only head has no Sonar analysis.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `857`
- [x] row `landing` stamped `landings/PLAN-CL-45.md`
- [x] row `plan_marshall_plan_id` stamped from the sender `rb-cl-45-task-envelope-and-diff-packages`
- [x] epic.md: a Watch for the missing waits and the `infeasible` gap; recurrence recorded on the `unknown`-keys watch
- [x] resume anchor and `queue-view.md` updated at the end of the pass

## Follow-Ups

- `PLAN-CL-46`, `PLAN-CL-47` wait on this plan (their tasks are the package files' tasks) and `PLAN-CL-48` waits on both; they are now unblocked by this dependency alone.
- No spec is staged or edited by this landing; the package gaps are a Watch to settle when `PLAN-CL-44` and `PLAN-CL-46` are outlined.
