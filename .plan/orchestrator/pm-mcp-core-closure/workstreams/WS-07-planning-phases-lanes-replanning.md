# WS-07: Planning Phases, Lanes and Re-Planning

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-07-planning-phases-lanes-replanning.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream builds the pure decisions of the planning and execute phases that the specification fixes and `pm-workflow` does not hold at `820d9a5c`: the self-review submission shape, the sanity-check phase and the land lane, the closed remediation actions, the initial lane router with its builder check, the re-planning of a running plan, and the Q-Gate, build-scope and light-gate decisions. Every plan builds a closed set of outcomes as a function over recorded values, with the unit text, the routes and the clients' rendering left to the assembly and the client repositories.

## Scope

- In scope: `Phase.SANITY_CHECK` and the lane choice of phases; the self-review submission (`criteria`, `unclaimed`, `conflicts`); the remediation actions, unit outcomes, decide/choose and the conservative fallback; `LaneRouter` and the `lane_route` record, the `refine_prompt` bound, the builder check and the evidence class; the re-planning record, triggers, unit, actions, guards, budget and fallback; the Q-Gate bypass predicate, the realized footprint's scope, the per-deliverable build scope, the light gate and the tie rule of `init.classify`.
- Out of scope: the chat revision of a plan (PLAN-CL-77); the findings write seam (PLAN-CL-51); the decision-log writer (PLAN-CL-32); the build map, `derive-verification`, the module graph and `domain-detect` (plan-architecture); the git trial-merge operation (plan-provider-git); the units' text and routes (`plan-marshall-mcp`); the finalize pipeline and merge path (WS-09).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-39-self-review-submission-shape | staged | The three-parameter submission replaces the older `results` shape; one deliverable with its ADR superseding `core-spi/004` |
| PLAN-CL-40-phase-sub-workflows-sanity-phase-and-land-lane | staged | The sanity-check phase value, lanes as a choice of phases, the land lane, the server-derived `change_type` and the simplify roster; gate of the workstream |
| PLAN-CL-41-remediation-units | staged | Closed action set and unit outcomes, unit template, decide/choose with the conservative fallback, call-site budgets |
| PLAN-CL-42-initial-lane-router | staged | `LaneRouter`, the `lane_route` record, the `refine_prompt` bound, the builder check, the outline-review counter and the evidence class |
| PLAN-CL-43-re-planning | staged | The re-planning record, triggers, the `replan` unit, actions and guards (`prerequisite_cycle`), budget and fallback |
| PLAN-CL-44-qgate-build-scope-and-lane-gate | staged | The Q-Gate bypass, the realized footprint's scope, the per-deliverable build scope, the light gate and the tie rule; partly waits on plan-architecture |

## Sequencing and Surface Notes

- PLAN-CL-40 runs first: it changes `Phase` and the four schemas that enumerate a phase value, the same files PLAN-CL-14, PLAN-CL-16, PLAN-CL-22, PLAN-CL-23 and PLAN-CL-51 touch; those plans and PLAN-CL-41 to PLAN-CL-44 merge `main` first. It gates PLAN-CL-41, PLAN-CL-42, PLAN-CL-43, PLAN-CL-44 and the plans of other workstreams that read the phase value (PLAN-CL-54, PLAN-CL-57, PLAN-CL-60, PLAN-CL-61, PLAN-CL-75).
- PLAN-CL-39 has no dependency and shares no code file with the others; it is the one the self-review of the finalize plans waits on (PLAN-CL-50). PLAN-CL-48's own-call conflict items are refused as unknown until PLAN-CL-50.
- `WorkflowStatusCodec.MEMBERS` is edited by PLAN-CL-42 (one member, `outline_review_revisions`), PLAN-CL-43 (the typed re-planning members), PLAN-CL-14, PLAN-CL-22 and others: one member per plan, in schema order, the later plan merges `main` first (R08). `LoopBackBudget` is shared by PLAN-CL-41, PLAN-CL-42 and PLAN-CL-43.
- PLAN-CL-41 and PLAN-CL-44 both wait on PLAN-CL-51 (the findings write seam). The `decision.blocks` half of PLAN-CL-41, the `outline.change-type` record of PLAN-CL-40, the `lane.budget` record of PLAN-CL-44 and the decision-log appends of PLAN-CL-43 all need the writer of PLAN-CL-32 (the register lists it for PLAN-CL-41 only; the other plans build the record's content and append through the writer when it exists).
- PLAN-CL-44 waits outside the epic: PLAN-AR-02 (build map, `derive-verification`), PLAN-AR-07 (`domain-detect`), the module graph (PLAN-AR-01, PLAN-V2-14) and, for the light gate's neighbours, the file neighbours resource of PLAN-AR-08, which the register does not list and the orchestrator should add. Its deliverables 1 and 2 wait on none of them; deliverables 4 and 5 may be reported not built.
- PLAN-CL-43 waits on the trial-merge operation of PLAN-PV-01 only for the value its detection takes as input; its epic-row staging of a follow-up needs the epic engine (PLAN-CL-08, PLAN-CL-10) and is reported as waiting if the seam is absent.
- The `doc/plans/phase-sub-workflows.adoc` and `initial-lane-router.adoc` package files are edited by two plans each (PLAN-CL-40 and PLAN-CL-44; PLAN-CL-42 and PLAN-CL-44): each plan removes only its own tasks.
