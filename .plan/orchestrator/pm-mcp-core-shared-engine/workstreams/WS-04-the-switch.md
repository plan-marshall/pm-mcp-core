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
| PLAN-SE-06-pm-works-with-the-core | staged | switch 1: loading and composing |
| PLAN-SE-14-the-readers-take-the-model-of-the-core | staged | switch 2: process view, chat, decisions, models |
| PLAN-SE-15-verification-is-one-pass-of-the-core | staged | switch 3: the callers of the validator, the checks |
| PLAN-SE-16-the-engine-in-force-is-the-core | staged | switch 4: the interpreter; stored plans go on |
| PLAN-SE-17-the-diagrams-and-the-tests-stand-on-the-core | staged | the last users of the old code let go |
| PLAN-SE-07-the-moved-code-is-deleted | staged | deletion, specification split |
| PLAN-SE-18-what-pm-keeps-has-one-home | staged | `ast` and `dsl` end; mechanical |
| PLAN-SE-08-the-unit-files-are-called-cwf | staged | the fixtures; three pull requests |
| PLAN-SE-19-the-code-reads-cwf-alone | staged | code, default units, schema text |
| PLAN-SE-20-the-documents-say-cwf | staged | documents and comments |

## Sequencing and Surface Notes

- Strictly one after the other, in the order of the table. SE-06 to SE-19 run with no other plan in `pm-workflow`.
