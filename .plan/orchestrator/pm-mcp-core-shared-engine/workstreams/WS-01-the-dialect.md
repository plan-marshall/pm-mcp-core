# WS-01: The dialect

epic: pm-mcp-core-shared-engine

> Charter document for one workstream. It is tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

What a plan adds to a workflow is written down as a dialect of the core, and the core reads and prints every unit with it. Done when the comparison with the old parser is green for every unit.

## Scope

- In scope: the dependency and its guards, the package `dialect`, the page on the artifact flow
- Out of scope: running and verifying a plan

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-SE-01-the-plan-dialect-reads-every-unit | staged | dependency, words, clauses, step kinds; P1 for reading |

## Sequencing and Surface Notes

- Additive. Waits for nothing any more: PLAN-CL-108 and PLAN-CL-110 have landed, and the operator approved the dependency on 2026-12-28.
