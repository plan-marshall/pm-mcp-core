# WS-02: The engine

epic: pm-mcp-core-shared-engine

> Charter document for one workstream. It is tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

pm's interpreter is separated from what pm does between two states, and the core's interpreter takes its place behind the same seam. Done when the whole suite of the engine is green on both.

## Scope

- In scope: the package `engine`, the adapters of status, primitives, atoms and steps; what the dialect of WS-01 has to follow in the core before them (PLAN-SE-09, PLAN-SE-10)
- Out of scope: the switch of the product (WS-04)

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-SE-02-the-interpreter-is-separated | shipped | #1354 and #1361; `landings/PLAN-SE-02.md` |
| PLAN-SE-09-the-dialect-follows-the-core | staged | turns the builds green after #73 |
| PLAN-SE-10-the-dialect-and-the-product-agree | staged | blanks, characters, `text?`, settled outcomes |
| PLAN-SE-11-the-dialect-does-the-work-of-a-state | staged | status, primitives, atoms, inputs, steps |
| PLAN-SE-12-a-version-becomes-a-runtime | staged | every composed version verified by the core |
| PLAN-SE-03-the-engine-runs-on-the-core | staged | adapter, one state at a time; P1, P3, P4 |

## Sequencing and Surface Notes

- SE-09, SE-10, then SE-11 and SE-12 in any order, then SE-03. Outside: cuioss/cui-workflow#73 for all, #74 point 1 for SE-11 and point 2 for SE-12; #70 has landed on 2026-12-30.
