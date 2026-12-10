# WS-04: Plan control and holds

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-04-plan-control-and-holds.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the operator's control of a plan's life in the engine: pausing and starting a plan, ending it with a typed outcome and archiving it, reading and writing its settings, and the holds that tell the operator why a plan waits (`stalled`, `integrity_hold`, `overdue`), with the CI-wait record the `overdue` hold reads. It closes when the acts, the archive writer, the end port, the hold record with its kinds and the CI-wait record exist as tested engine code at the head of `main`, and every route, client command, provider operation and unit text they need is owed to `plan-marshall-mcp`, `pm-mcp-clients` or the provider plans in the landing messages. It closes the packages `plan-and-epic-control` (plan half) and `stall-clocks-and-overdue-waits`, and the CI-wait task of `ci-contract-finalize-operations`.

## Scope

The slice is the plan half of `plan-and-epic-control`, the overdue task of `stall-clocks-and-overdue-waits` and Task 5 of `ci-contract-finalize-operations`. The plain-Java engine acts live in `pm-workflow` with their ports in `pm-core` `core.spi` (precedent `QueueTaskCreator`), implemented by `pm-runtime`, because `pm-runtime` may not depend on the engine.

- In scope: `WorkflowStatus` and its codec and schema members for `pause`, the typed plan outcome and the CI-wait record; the pause, start, end and settings acts with their audit records and ports; the archive writer `PlanArchive`, `PlanLocation` and the end port `ScopeEnd`; the hold record, its six kinds and the acts of `stalled` and `integrity_hold`; the `overdue` hold, its detector, record `plan_overdue` and acts `observe_now` and `cancel_run`; their developer guides, ADRs, watch items and Traceability rows.
- Out of scope: the operator report and the process tree that read the holds (WS-05, `PLAN-CL-20` to `PLAN-CL-24`); the epic's own acts and ends (WS-03, `PLAN-CL-09`, `PLAN-CL-13`); the derivation of the holds `held` and `landing_failed` (owed to `PLAN-CL-08`, `PLAN-CL-09`, `PLAN-CL-13`); the finalize pipeline's stall-watched waits (WS-09); the provider operations (observe a run, cancel a run, close a pull request with a comment: the provider epic, `PLAN-PV-02`, `PLAN-PV-04`); the routes, clients and the unit text.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-14-plan-activity-pause-and-start | staged | The typed `pause` record, the derived activity, the pause and start acts, the three engine pause points |
| PLAN-CL-15-plan-archive-writer-and-end-port | staged | The `PlanArchive` writer with crash recovery, `PlanLocation`, the `ScopeEnd` port (plan and epic halves) |
| PLAN-CL-16-plan-ends-and-settings | staged | The typed plan outcome, the end transaction through `plan.aborted`, settings read, write, validate and compose |
| PLAN-CL-17-plan-holds | staged | The hold record with six closed kinds, the acts of `stalled` and `integrity_hold`, the shared act surface |
| PLAN-CL-18-ci-wait-record | staged | The `CiWaitRecord` (expected duration, wait began, last observed change, `Retry-After` deferral) and its store |
| PLAN-CL-19-overdue-hold | staged | The `overdue` hold derived on read, `plan_overdue`, the two factors, the acts `observe_now` and `cancel_run` |

## Sequencing and Surface Notes

- Chain: `PLAN-CL-14`, `PLAN-CL-15` and `PLAN-CL-18` have no dependency and can start together on disjoint code; `PLAN-CL-16` needs `PLAN-CL-15`; `PLAN-CL-17` needs `PLAN-CL-14` (and should land after `PLAN-CL-16`, see below); `PLAN-CL-19` needs `PLAN-CL-18` and `PLAN-CL-17`.
- Undeclared edges to settle before emit: `PLAN-CL-17 -> PLAN-CL-16` (the integrity-abort cancel uses the typed outcome and the end classification of `PLAN-CL-16`); `PLAN-CL-08 -> PLAN-CL-14, PLAN-CL-16` (the epic inbox record is written in the act transactions of those plans); `PLAN-CL-09` and `PLAN-CL-13` read the epic-end half of the `ScopeEnd` port of `PLAN-CL-15` without a `Depends on` edge.
- Shared surface, the one real hazard: `PLAN-CL-14` (`pause`), `PLAN-CL-16` (the typed outcome), `PLAN-CL-18` (the CI-wait member) and `PLAN-CL-22` (the seven members missing from `WorkflowStatusCodec.MEMBERS` and the `@Disabled` `membersEqualSchema` parity test, lines 84-89) all edit `WorkflowStatus`, `WorkflowStatusCodec`, `status.schema.json` and `WorkflowStatusSchemaParityTest`. A field outside `MEMBERS` is refused at `:560` and the members stay in schema order, so whichever lands second merges `main` first; recommend `PLAN-CL-22` first, or the gate deciding the order.
- Also shared: `AuditEvent` (`PLAN-CL-14`, `-16`, `-17`, `-19`), `Hold.java` and `HoldKind.java` (`PLAN-CL-17` creates, `PLAN-CL-19` adds the kind `overdue` only), `doc/plans/plan-and-epic-control.adoc` and `doc/plans/README.adoc` (each plan deletes only its own task or row), `doc/Traceability.adoc` and `doc/LogMessages.adoc` [append].
- Waits outside the epic: `PLAN-PV-02` (the observation operation behind `observe_now`), a cancel-run operation no provider plan names, and a close-pull-request-with-comment operation (`CiProvider` has `whoami`, `issueView`, `issueComment` and `prView` only at `d9f4aa11`; recommend `PLAN-PV-04`). None blocks the engine work: the ports are built here.
- Assignments this draft makes: the acts `observe_now` and `cancel_run` of `overdue` had no owner and are `PLAN-CL-19`'s; `RecycleCause` has no operator cause, so `PLAN-CL-17` adds it.
- Open operator questions: where the derivation of the overdue hold lives (a new detector beside the stall's, recommended; `PLAN-CL-19`); whether the CI-wait record is a typed top-level member of the status or a store of its own (`PLAN-CL-18`, hypothesis to verify at the outline).
