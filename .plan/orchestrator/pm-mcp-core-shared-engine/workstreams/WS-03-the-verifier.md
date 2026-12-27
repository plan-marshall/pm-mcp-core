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
| PLAN-SE-04-the-validator-is-split-into-checks | staged | neutral split; needs no dependency |
| PLAN-SE-05-the-plan-rules-run-in-the-core | staged | rule set, the known differences; P2 |

## Sequencing and Surface Notes

- SE-04 waits outside for PLAN-CL-110. SE-05 needs SE-01 and SE-04. Disjoint from WS-02 but for the package `dialect`, which SE-03 and SE-05 both extend.
