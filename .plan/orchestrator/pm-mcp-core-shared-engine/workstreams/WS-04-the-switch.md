# WS-04: The switch

epic: pm-mcp-core-shared-engine

> Charter document for one workstream. It is tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The product reads, verifies and runs with the core, the moved code goes, and the unit files get the suffix of the format. Done when pm holds nothing the core has.

## Scope

- In scope: every reader of a unit, the diagrams, the deletion, the specification of the workflow DSL, the rename
- Out of scope: new behaviour the core offers (WFP-11)

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-SE-06-pm-works-with-the-core | staged | the switch; the old code stays |
| PLAN-SE-07-the-moved-code-is-deleted | staged | diagrams, deletion, documents split |
| PLAN-SE-08-the-unit-files-are-called-cwf | staged | `.pmwf` becomes `.cwf` |

## Sequencing and Surface Notes

- Strictly one after the other. SE-06 and SE-08 run with no other plan in `pm-workflow`.
