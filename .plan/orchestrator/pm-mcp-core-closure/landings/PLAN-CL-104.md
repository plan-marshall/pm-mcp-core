# Landing Analysis: PLAN-CL-104 — Engine leftovers

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1207 (merged by the merge queue as 86d246ef0, 2026-12-24)

> Landing record for PLAN-CL-104, a `land-spec` run (sender `rb-cl-104-engine-leftovers`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1207 is merged at `86d246ef0`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 4 of 4.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 an infeasible task is settled only by doing something about it | **partial** | the guard at submit and apply is there; the landed wait, a dropped deliverable and the outline re-entry are not covered (M1 to M3) |
| D2 the calling step in the history | met | `caller_path` in schema, codec, writer and four readers |
| D3 recurrence by component and rule | met | one `DuplicateKey` for both comparisons |
| D4 the secret parameter | met | grammar, parser, renderer, range check, `OperatorAct.toString`, the list of acts |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`); the orchestrator re-read the lines behind all three majors. None is reproduced by a run.
- **Verdict:** 0 blockers, 3 majors, all in D1.
- **M1 (layer 3):** after a wait has landed and nothing is runnable, the unit's `done` goes to `execute.verify-sweep` (`ReplanUnit.java:187`), and no checkpoint runs on that route. The exit barrier, as State Catalogue 03 states it, asks whether every task is terminal, and `infeasible` is terminal: the plan can complete with the part undone. Phase Workflows 08 promises that the trigger is raised once more, and `workflow-engine.adoc` that the plan does not reach `all_complete`.
- **M2 (layer 3):** `RevisionGuards.answered` (`:269-283`) reads only the changes of the present revision. An infeasible task whose deliverable an earlier revision removed or deferred keeps its evidence (Phase Workflows 08), raises the trigger, and can then be answered neither by an amendment nor by a removal, because the deliverable is no active one (`DELIVERABLE_UNKNOWN`).
- **M3 (layer 3):** a re-entry at the outline counts as an answer, but `TaskDerivation.presentProfiles` (`:538-543`) derives only a profile no other task of the deliverable holds. Where a second task has the infeasible task's profile, or the task is a `documentation` task (`profileOf` is empty), no successor is written and the task counts as settled.

## Minors kept here (no deliverable)

- Any loop-back leaves every infeasible task out of its chain, also one that is not the answer to its trigger.
- `PlanProcessStates.derive` is keyed by the bare state id, not by the call site.
- `LessonFrontMatter.java:44`, `LessonStore.java:631` and `LessonSubmission.java:246` still call `rule` alone the recurrence key.
- Hypermedia Format 02 says a secret on a link is "refused by the verifier"; that covers declared links, not those rendered from entity kinds.
- Nothing stops a parameter record's own `toString` from printing a secret; no such record exists.
- A re-planning record written before the change by a revision that did nothing still counts as an answer. Pre-1.0.

## Claims of the message found wrong

- "What this repository decides holds (`EnvelopeReturn` gives `infeasible_pending`)": no envelope return follows a landed wait (M1).
- Its open question is settled: repeated waits are bounded, each is charged to `replan_budget`, and a spent budget hands back.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311. The first Java 25 leg was cancelled at its 45-minute limit and passed on the rerun.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-83 deliverable 5**, which builds the exit barrier.
- M2 and M3: **PLAN-CL-106 deliverable 1**.
- The clients' epic `ui-improvements-2` can now be told the grammar form of the secret parameter and the list of acts.
