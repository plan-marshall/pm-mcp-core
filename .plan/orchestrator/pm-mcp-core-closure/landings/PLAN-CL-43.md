# Landing Analysis: PLAN-CL-43 — Re-planning a running plan

epic: pm-mcp-core-closure
workstream: WS-07
pr: #1170 (merged by the merge queue as 86b024c719a23164d965f81c26691a4a76e6c92c, 2026-12-22)

> Landing record for PLAN-CL-43, a `land-spec` run (sender `rb-cl-43-re-planning`, message `-001`). The run's message is a lead; what the orchestrator re-read at the merge commit is said below.

## Corroborated against ground truth

- #1170 is merged at `86b024c71` (89 files). `landing-check`: `complete: false`, `missing_keys` = `total_tokens` (recorded as unknown, not a defect). `review-gate` re-read 2026-12-22: 0 unresolved threads; the run counts 10 body findings by hand, the gate parsed none. Sonar, coverage and the merge-group run are as the run states them, not re-read.
- The entry points of the unit (`ReplanTriggers`, `ReplanUnit`, `ReplanApply`, `ReplanDeclarations`) have no caller in `src/main`; the record types, the codec and the residue sweep are wired. No defect below reaches anything that runs.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 typed record | met | `ReplanRecord`, `ReplanCodec`; a newer format is refused |
| D2 triggers | met | `ReplanTriggers`; once per evidence, order and threshold tested |
| D3 the unit | met as engine functions | the unit text is a test fixture, as planned |
| D4 actions, guards, apply | **partial** (the run says done) | M1, M3 to M5, M9; the instance version and the gap records are ports without an implementation, with their rows in `owed-outside.adoc` |
| D5 budget and fallback | met | `PM-WATCH-PHASE-133` and `-134` narrowed, not deleted (declared) |
| D6 decision-log residue | **partial** | (c) `WorkflowStatus` still defaults a null `counters` or `amendments` to empty; the run declares it as a false premise and pins it |
| D7 residue sweep | met with a declared deviation | an unreferenced snapshot is removed only once it is older than `workspace_rows_days` |
| D8 leftovers of PLAN-CL-87 | **partial** | protected path and re-derive closed; the deep lane keeps a hole (M8) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `86b024c71`; the orchestrator re-read the code, schema and specification behind every item of the table at that commit. Nothing was run.
- **Verdict:** 1 blocker for the wiring, 6 majors.

| Item | File | Triggering input | Effect |
|------|------|------------------|--------|
| **M1 blocker** (layers 1, 3) | `TaskGraphValidator.firstUnresolvedDependency`, `RevisionGuards.tasks` | an infeasible task with a pending dependent; `reintegrate_in_plan` | always refused `task_dependency_unresolved`; the plan can only defer, wait or hand back. No engine test has an infeasible task |
| M2 (layers 1, 3) | `EnvelopeReturn.java:177-185`, `ReplanUnit.gather` | a re-planned plan finishes its remaining tasks | `infeasible_pending` again, the evidence is judged already, no trigger; the unit throws |
| M3 (layer 3) | `ReplanApply.java:456-466` | `reentry: outline` with a `revised_intent` | the revised intent is dropped without a word |
| M4 (layer 3) | `ReplanApply.submit`, `:469-477` | a revised intent the acceptance refuses, or files that cannot be re-derived | the submit is accepted and charged, the apply refuses and has no exit; the plan is stuck |
| M5 (layer 2) | `RevisionGuards`, `ReplanFixtures.java:304` | — | the classifier rule is not applied and has no owed row; the dry-run is skipped when unwired; the deferred reviewed criterion has no test |
| M8 (layer 3) | `ReferencesStore.outlineGatePassed` | a deep plan after `revise` | `declared_files` can change after the gate (ADR `core-store/142` says so) |
| M9 (layer 3) | `PrerequisiteCycle.planBehind` | the submitting plan is not in the list, the other waits for its pull request | a cycle is accepted; both wait seven days |

- The leaf's M6 (instance version and gap records only as ports) is a declared, registered deviation and no defect; the writer of `gaps[]` has no owner yet (epic.md). Its M7 (Store Schemas 17 names `chat_id` and `turn_id`, the schema forbids them) is PLAN-CL-79 deliverable 5's change already.

## Claims of the run that do not hold

- "8 of 8 done": D4, D6 and D8 are partial.
- "Follow-ups of a `wait_for_prerequisite` are not recorded as `FollowUpRecord`s": they are (`ReplanApply.prerequisiteFollowUps`).
- The pull request says that the guards of PLAN-CL-87 are called through ports; only the re-derive entry is.
- The deviations of D6 (c) and D8 were declared, but the operator was not asked before the merge, as the spec's runner rule wants.

## Minors kept here (no deliverable)

- `doc/Traceability.adoc` labels the link to ADR 145 "ADR core-store/150" (the renumbering swept too far).
- `ReplanTriggers.evaluate`, `ReplanApply.expired` and `steppedOutUndecided` are missing in the register row.
- `submit`, `conservative` and `gather` do not check that no record is open; only the state advance prevents a second charge.
- `terminal` does not check the exit against the action; `endWait` takes `landed` after the deadline; `split_change` does not require `splitRef`.
- Pending tasks of an amended deliverable cannot be changed and run beside the new ones. New tasks get no size and no envelope packing, and no register row says so.
- A trial merge handed in beside a stronger trigger is not logged.

## Metrics and Anomalies

- Tokens and effort: unknown. Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.
- One operator question (CI red from `main`, `pm-provider-git`). The first merge-queue run failed on Maven Central (429), the second merged.
- Runbook lessons of the run: one misplaced import made the gate rewrite 601 files; two fast failures lowered the learned build bound below the gate's duration.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

Routed by the standing rule for leftovers (operator, 2026-12-13); PLAN-CL-77 is the first consumer of this path:

- M1, M2: **PLAN-CL-77 deliverable 5**, with one question to the operator.
- M3 to M5: **PLAN-CL-77 deliverable 6**.
- M8, M9: **PLAN-CL-77 deliverable 7**.
- Notes in PLAN-CL-12 (the follow-up record holds no surface) and PLAN-CL-83 (which infeasible tasks count).
