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
- In scope (operator answer G15, 2026-12-11): the configuration model of roadmap Milestone 6 (`pm://project/config`), engine side: the compiled default table with its values taken from the owners' constants (reviewed by the operator at the outline), the closed readers of `project.json`, `workflow.json` and `local-config.json`, the effective-configuration resolver over its chain with sources, `config_hash` and the read model; a new package `configuration-model` (`PLAN-CL-86`). The route, the local API, `pm-operator config` and the handshake wiring are owed to `plan-marshall-mcp` and `pm-mcp-clients`.
- Out of scope: the operator report and the process tree that read the holds (WS-05, `PLAN-CL-20` to `PLAN-CL-24`); the epic's own acts and ends (WS-03, `PLAN-CL-09`, `PLAN-CL-13`); the sources of the holds `held` (`PLAN-CL-08`, `PLAN-CL-12`) and `landing_failed` (a failed short landing: `PLAN-CL-82` deliverable 2; a failed epic landing: `PLAN-CL-84` deliverable 4); the finalize pipeline's stall-watched waits (WS-09); the provider operations (observe a run, cancel a run, close a pull request with a comment: the provider epic, `PLAN-PV-02`, `PLAN-PV-04`); the routes, clients and the unit text.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-14-plan-activity-pause-and-start | staged | The typed `pause` record (single owner of `pause`), the derived activity, the pause and start acts, the three engine pause points; names its call of `NeedsOperatorSource` (PLAN-CL-24) through a port |
| PLAN-CL-15-plan-archive-writer-and-end-port | staged | The `PlanArchive` writer with crash recovery, `PlanLocation`, the `ScopeEnd` port (plan and epic halves) |
| PLAN-CL-16-plan-ends-and-settings | staged | The typed plan outcome, the end transaction through `plan.aborted`, settings read, write, validate and compose; depends on PLAN-CL-15 and PLAN-CL-22 (`terminal_reason`, H9); no emit wait (H1) |
| PLAN-CL-17-plan-holds | staged | The hold record with six closed kinds, the acts of `stalled` and `integrity_hold`, the shared act surface, an operator `RecycleCause`; depends on PLAN-CL-14 and PLAN-CL-16 |
| PLAN-CL-18-ci-wait-record | staged | The `CiWaitRecord` (expected duration, wait began, last observed change, `Retry-After` deferral) and its store |
| PLAN-CL-19-overdue-hold | staged | The `overdue` hold derived on read by a new detector class (G12), `plan_overdue`, the two factors, the acts `observe_now` and `cancel_run`; names its call of `NeedsOperatorSource` through a port; depends on PLAN-CL-18 and PLAN-CL-17; ports `WaitObservation` and `RunCancellation` adapted by the assembly; no emit wait (H1) |
| PLAN-CL-86-configuration-model | staged | The compiled default table, the closed readers of the three configuration files, the effective-configuration resolver, `config_hash` and the read model of `pm://project/config`; switches `CleanupSettings` (CL-29) and `EpicSettings` (CL-08) if they landed first (G15) |

## Sequencing and Surface Notes

- Chain: `PLAN-CL-14`, `PLAN-CL-15`, `PLAN-CL-18` and `PLAN-CL-86` have no dependency and can start together on disjoint code; `PLAN-CL-16` needs `PLAN-CL-15`; `PLAN-CL-17` needs `PLAN-CL-14` and `PLAN-CL-16`; `PLAN-CL-19` needs `PLAN-CL-18` and `PLAN-CL-17`.
- Edges from other workstreams, all declared in the specs: `PLAN-CL-08` depends on `PLAN-CL-14` and `PLAN-CL-16` (its D4 wires the `EpicPlanFollow` calls into their act transactions); `PLAN-CL-09` and `PLAN-CL-13` depend on `PLAN-CL-15` (the epic-end half of `ScopeEnd`); `PLAN-CL-21`, `PLAN-CL-24`, `PLAN-CL-31` and `PLAN-CL-38` on `PLAN-CL-15`; `PLAN-CL-55` on `PLAN-CL-18` and `PLAN-CL-19`.
- Shared surface, the one real hazard: `PLAN-CL-14` (`pause`), `PLAN-CL-16` (the typed outcome), `PLAN-CL-18` (the CI-wait member), `PLAN-CL-42` (`outline_review_revisions`, WS-07) and `PLAN-CL-22` (five of the seven members missing from `WorkflowStatusCodec.MEMBERS` and the `@Disabled` `membersEqualSchema` parity test, lines 84-89) all edit `WorkflowStatus`, `WorkflowStatusCodec`, `status.schema.json` and `WorkflowStatusSchemaParityTest`. A field outside `MEMBERS` is refused at `:560` and the members stay in schema order, so whichever lands second merges `main` first; recommend `PLAN-CL-22` first, or the gate deciding the order.
- Also shared: `AuditEvent` (`PLAN-CL-14`, `-16`, `-17`, `-19`), `Hold.java` and `HoldKind.java` (`PLAN-CL-17` creates, `PLAN-CL-19` adds the kind `overdue` only), `doc/plans/plan-and-epic-control.adoc` and `doc/plans/README.adoc` (each plan deletes only its own task or row), `doc/Traceability.adoc` and `doc/LogMessages.adoc` [append].
- Waits outside the epic: `PLAN-PV-02` (the observation operation behind `observe_now`) and `PLAN-PV-04` deliverable 5 (`ci.cancel-run` behind `cancel_run`, and `ci.pr-close` for the PR close of a plan end in `PLAN-CL-16`). None blocks the engine work: the ports are built here.
- Assignments this draft makes: the acts `observe_now` and `cancel_run` of `overdue` had no owner and are `PLAN-CL-19`'s (confirmed by G12); `RecycleCause` has no operator cause, so `PLAN-CL-17` adds it; the needs-operator kinds of the pause (`PLAN-CL-14`) and of `overdue` (`PLAN-CL-19`) are each plan's call of `NeedsOperatorSource` (`PLAN-CL-24`, WS-05) through a port with no hard edge.
- `PLAN-CL-86` (G15): until it lands, `PLAN-CL-08` and `PLAN-CL-29` read their defaults from the owners; it switches `EpicSettings` and `CleanupSettings` only if they landed first. The operator reviews the compiled-default table at its outline.
- Settled questions: the overdue derivation is a new detector class beside the stall's (G12, `PLAN-CL-19`). Left to the outline: whether the CI-wait record is a typed top-level member of the status or an extension of `active_jobs` (`PLAN-CL-18`, decided against ADR `core-store/001` and recorded in the ADR).
