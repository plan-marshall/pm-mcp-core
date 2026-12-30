# WS-03: The verifier

epic: pm-mcp-core-shared-engine

> Charter document for one workstream. It is tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The validator becomes a list of checks, and pm's own run as a rule set in the core's pass. Done when every fixture has the verdict it has today.

## Scope

- In scope: the package `verify`, the rule set of the dialect
- Out of scope: the switch of the callers (WS-04)

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-SE-04-the-validator-is-split-into-checks | shipped | #1353; `landings/PLAN-SE-04.md` |
| PLAN-SE-05-the-plan-rules-run-in-the-core | staged | the rule set: plan checks and invariants |
| PLAN-SE-13-one-verdict-from-both-verifiers | staged | the known differences, the ids, the comparison; P2 |

## Sequencing and Surface Notes

- SE-05 needs SE-10, SE-13 needs SE-05 and SE-12 and waits outside for cuioss/cui-workflow#74, points 1 and 2. Disjoint from WS-02 but for the package `dialect`, which both extend.
