# WS-02: The engine

epic: pm-mcp-core-shared-engine

> Charter document for one workstream. It is tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

pm's interpreter is separated from what pm does between two states, and the core's interpreter takes its place behind the same seam. Done when the whole suite of the engine is green on both.

## Scope

- In scope: the package `engine`, the adapters of status, primitives, atoms and steps; what the dialect of WS-01 has to follow in the core before them (PLAN-SE-09)
- Out of scope: the switch of the product (WS-04)

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-SE-02-the-interpreter-is-separated | staged | neutral split; needs no dependency |
| PLAN-SE-09-the-dialect-follows-the-core | staged | before SE-03; two pull requests, the first turns the builds green |
| PLAN-SE-03-the-engine-runs-on-the-core | staged | adapter, one state at a time; P1, P3, P4 |

## Sequencing and Surface Notes

- SE-02 waits outside for PLAN-CL-117. SE-03 needs SE-01, SE-02 and SE-09, and waits outside for the answer of `cui-workflow` to the pruned outcome.
