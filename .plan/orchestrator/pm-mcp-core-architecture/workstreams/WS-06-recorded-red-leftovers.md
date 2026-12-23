# WS-06: Recorded-red leftovers

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-06-recorded-red-leftovers.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns what the re-read of the open layer-3 minors on 2026-12-23 found worth building: how a red gate is recorded when a baseline warning stands beside coverage debt (PLAN-AR-23 L3-2), when a second red run of one tree shows other base failures (PLAN-AR-28 L3-1), and what is kept of the cause when a settlement step fails (PLAN-AR-23 L3-3). It opens no new scope; the other ten findings are accepted in `closing-register.md`. It closes when its one plan lands, and it is meant to be the last of the epic.

## Surface

`core.build` (`BaselineRedRow`), `runtime.job` (`ChangeLedgerRowStep`, `SubprocessJobRunner`), their tests, developer guides and ADRs, and the job-runtime specification of the gate honesty.

## Plans

- PLAN-AR-29-recorded-red-leftovers
