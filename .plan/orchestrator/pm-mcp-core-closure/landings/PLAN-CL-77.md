# Landing Analysis: PLAN-CL-77 — The chat on a plan

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1198 (merged by the merge queue as aa7550861, 2026-12-23)

> Landing record for PLAN-CL-77, a `land-spec` run (sender `rb-cl-77-chat-plan-revision`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1198 is merged at `aa7550861`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.
- The chat's apply has no caller here; its adapters are registered in `owed-outside.adoc`. The rule of the infeasible task (F3 to F5) is in the engine itself.

## Deliverable Fidelity vs Spec

The run claims 7 of 7.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the proposal window | met | its own `PausePort`, because `core.spi` has none |
| D2 the apply | **partial** | F6 |
| D3 chat inside a decision | **partial** | F1, F2; reading the plan's context is not built and not reported |
| D4 the plan's intent | met | the follow-up has no accept path yet |
| D5 the infeasible task | **partial** | F3, F4, F5 |
| D6 the submit refuses what the apply refuses | met | one `precheck` for submit, accept and apply |
| D7 two holes | met | the cycle through the own pull request; the outline hole of PLAN-CL-87 |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `aa7550861`; the orchestrator re-read the lines behind all six majors. F1, F2, F3 and F6 are confirmed; F4 and F5 are read and need the failing test.
- **Verdict:** 0 blockers, 6 majors.
- **F1 (layer 2): the wrong reason.** A decision is closed with `asking_task_removed` (`PlanChatApply.java:68`); State Catalogue 16 `:83` and Store Schemas 14 `:145` say `removed_by_revision`.
- **F2 (layers 1 and 2): a held task that the revision keeps stays held** (`PlanChatApply.withdrawn`). Phase Workflows 08 `:138` withdraws every held task; the plan's own spec was narrower, and the run followed it.
- **F3 (layer 2): a wait counts as an answer** (`WorkflowStatus.answeredInfeasibleTasks`). ADR `workflow-engine/038` and the guide say it does not. No test covers the method.
- **F4 (layer 1): a re-planning that leaves the infeasible part untouched settles it.** The plan can end as complete with a deliverable undone. The spec asked for this rule.
- **F5 (layers 1 and 3): a plan re-authored through the outline may never end,** because the exit `reauthor` answers nothing (`ReplanApply.java:640`).
- **F6 (layer 2): the epic is told outside the transaction** (`PlanFollow.onRevision`), against the Javadoc and the guide; a retried boundary tells it twice.

## Minors kept here (no deliverable)

- A chat's revision with the re-entry `outline` writes no amendment and no report; a chat's revision is refused while an infeasible task has a waiting successor.
- A decision that a state asked is never withdrawn (ADR 005 records it).
- `ProposalWindow` (`:120`, `:171`): a pause can be asked for twice too few or stay after its chat closed; a restart loses the release.
- An accept that ends in `conflict` can use up the proposal.
- A running plan without a boundary task gets an exception instead of a refusal.
- `IntentRevision.FollowUp` has no accept path and no owed row; the owed rows do not name `SubmitInput.pullRequest`.
- Two assertions cannot fail (`outsideTheSurfaceChangesNothing`, `planFinishes`).

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- F1, F2, F6 and the accept outside the window: **PLAN-CL-80 deliverable 7** (now 7). F3, F4, F5: **PLAN-CL-104 deliverable 1** (new, the shared leftover plan).
- Corrections in PLAN-CL-79, -80 and -83.
