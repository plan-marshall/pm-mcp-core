# WS-10: Start sources, units and levels, the process designer, the lesson lifecycle, access grants

epic: pm-mcp-core-closure

> Charter document for one workstream, a coherent slice of the epic with its own goal and surface. Lives at `workstreams/WS-10-start-sources-units-lessons-grants.md` and is tracked in the `workstreams[]` field of the epic header, `status.json`. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream closes the engine side of how work enters the system and of what a project may change about its own process: the sources a start can take (clients, external issues and pull requests, documents, the epic ledger), the levels and recipes of units with the process designer built on them, the lesson lifecycle after the store that is already shipped, and the operator's cross-project access grants. It closes when each of its packages (`start-from-clients`, `start-source-intake`, `recipe-workflows`, `process-designer`, `lesson-lifecycle`, `access-grants`) is built in `pm-core`, `pm-workflow` and `pm-runtime` up to the line where the routes, the `.pmwf` units, the verbs and the clients (owed to plan-marshall-mcp and pm-mcp-clients) take over; one plan, PLAN-CL-66, stays parked until its outside blocker lifts.

## Scope

- In scope: the start gate, create re-checks and the sources of a start (`pm-runtime` start, `pm-core` stores); source intake (screening, fail-closed, documents, ledger sources); the machine level of units, the recipe descriptor, registry and re-check; the designable set, the installed-units model, name confinement, the designer catalogue, validation with its dry run, placing decisions, the project-level landing; the call-graph expansion keys; the lesson submit, audience, upstream release, recurrence, maintenance, retention, operator acts and the stalled population; the grant record, its three stores, the operator act, the check and its hold.
- Out of scope: the routes, `.pmwf` units, verbs and primitive registrations (plan-marshall-mcp); the clients (pm-mcp-clients); the granted provider reads (PLAN-PV-07, providers epic); the finalize and planning-phase workstreams, which this workstream's plans call into (PLAN-CL-40, PLAN-CL-05, PLAN-CL-23); the chat workstream (WS-12), which waits on PLAN-CL-59.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-59-start-from-clients | staged | The start gate, sources as a list, issue and PR, lesson and local-changes sources, options asked when needed; 5 deliverables |
| PLAN-CL-60-source-intake-external-sources | staged | `rate_limited`, screening once stored, fail closed, claimed lesson ends with the landing, PR instruction file flag; 5 deliverables |
| PLAN-CL-61-source-intake-documents-and-ledger | staged | Documents copy and move, epic ledger sources, entries addressed like plans, loopback only; 4 deliverables |
| PLAN-CL-62-unit-levels-and-recipes | staged | Machine level and unit resolver, recipe codec, registry and places, recipe as the process, recipe start re-check; 5 deliverables |
| PLAN-CL-63-process-designer-designable-set-and-validation | staged | Designable set and INV-AXIS-1, no first copy, installed units model, name confinement; 4 deliverables |
| PLAN-CL-64-process-designer-catalogue-and-placing | staged | Catalogue from the registries, validation with the dry run, placing and removal decisions; 3 deliverables |
| PLAN-CL-65-call-graph-keys-by-unit | staged | Qualify the call-graph expansion keys by unit, verify-first; 1 deliverable |
| PLAN-CL-66-process-designer-project-placing | parked | Project-level placing as a short landing; blocked outside on `git.land-unit` and an owner for the short-landing family; 3 deliverables |
| PLAN-CL-67-lesson-lifecycle-submit-and-audience | staged | `submit:lesson`, audience, upstream release, arch-constraint recurrence; 4 deliverables |
| PLAN-CL-68-lesson-lifecycle-maintenance-and-acts | staged | Maintenance submits, retention sweep, operator acts, stalled population; 4 deliverables |
| PLAN-CL-69-access-grants-record-and-check | staged | Grant record, three stores and entry move, operator act, the check and `grant_missing`; 4 deliverables |
| PLAN-CL-82-short-landings-and-create-scope-sequence | staged | The short landings `git-land-<kind>` with their hold, the `start.create-scope` write order and its reconcilers, the level-1 validator stages 1, 3, 4, 5 and the cleaning mode |

## Sequencing and Surface Notes

- Chains: CL-59 then CL-60 and CL-61 (both also wait for CL-40; CL-61 for CL-05); CL-62 then CL-63 then CL-64 (also CL-23) then CL-66 (parked); CL-67 then CL-68; CL-61 then CL-69 (deliverable 2 only). CL-65 is independent; CL-62 and CL-59 have no edge in the register (see the findings below).
- Three chains are disjoint from each other and may run in parallel: the start-sources chain (CL-59 to CL-61, CL-69), the units chain (CL-62 to CL-66) and the lessons chain (CL-67, CL-68). CL-65 runs at any time.
- Surface overlaps inside the workstream: `PendingEntryCreation.java` (CL-59, CL-60, CL-61, CL-69: CL-61 changes the epic target, CL-69 adds the move of the entry's grant lines); `LessonStore.java` (CL-59, CL-60 read; CL-67 and CL-68 edit); `CompiledInvariants.java` (CL-62, CL-63, CL-65); `PlanInstanceComposer.java` (CL-62, CL-63, CL-66); `PeriodicSweep.java` and `SweepStep.java` (CL-60, CL-68); `CoreLogMessages.java`, `RuntimeLogMessages.java`, `WorkflowLogMessages.java`, their `doc/log-messages/` listings, `doc/Traceability.adoc` and `doc/plans/README.adoc` (every plan, append only).
- Overlaps with other workstreams: `PlanProcessStates.java` (CL-23, CL-24); `InvariantId.java` and `CompiledInvariants.java` with the planning-phases plans (CL-40, CL-42); `LessonStore.java` claim and end callers with CL-08 (`epic.next-work`).
- Unowned seams the gate must see: the short-landing family `git-land-<kind>` (`prepare`, `commit`, `await-merge`, the failed terminals) has no builder in any plan of this workstream, although the register names CL-60 for it; the `start.create-scope` write sequence (plan scope, journal order, queue row, lesson claim, entry deletion) has no package task; the level-1 start validator is built only to stage 2 (`IngestionValidator`).
- Parked: CL-66 stays parked until the operator names an owner for the short-landing family and plan-marshall-mcp provides `git.land-unit`.
