# WS-05: Closing leftovers

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-05-closing-leftovers.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the deliverable-grade findings of the last landings of WS-02 and WS-04 that no staged plan carried, so the epic can close on them: the documentation verbs' demonstration, two tests that cannot fail and a false Traceability statement (PLAN-AR-24), the three native-image registrations of schemas that only tests read (PLAN-AR-26), one owed-outside obligation that lived only in narrative (PLAN-AR-07), and what the landing of PLAN-AR-23 left: the debt-only red stamped without proof that the debt is the only failure, two missing tests, two tests that cannot fail, and the register and traceability entries. It opens no new scope: every item was re-read at the head of `main` before it was staged. It closes when its one plan lands.

## Scope

The workstream exists because the charters of WS-02 and WS-04 (and, since the landing of PLAN-AR-23, WS-03) were archived with their last row (the epic's two packages are different and a plan that spans both belongs to neither).

- In scope: `pm-core` packages `core.domain.documentation` (tests), `core.store` (`PathConfinementTest`), `core.catalogue` (the guard test and the native-image registration), the guide `core-catalogue.adoc`; `core.build` (`BaselineRedRow`), `core.store` (one Javadoc), `pm-runtime` `runtime.job` (`ChangeLedgerRowStep`) with their guides and ADR `core-build/024`; and the rows and entries of `doc/Traceability.adoc` and `doc/plans/owed-outside.adoc`.
- Out of scope: the layer-3 minors of the PLAN-AR-23, -24, -26 and -27 landings (kept in their landing records, staged only on the operator's word); the verification owed to `plan-marshall-mcp` (R24).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-AR-28-closing-leftovers-docs-tests-and-registration | shipped (#1178) | The PLAN-AR-24, PLAN-AR-26 and PLAN-AR-23 findings and the PLAN-AR-07 owed-outside row; seven deliverables |

## Sequencing and Surface Notes

- One plan, so no ordering inside the workstream.
- Surface overlap with the closure and kit plans in flight: `doc/Traceability.adoc` and `doc/plans/owed-outside.adoc`; the overlap prompt at emit decides.
