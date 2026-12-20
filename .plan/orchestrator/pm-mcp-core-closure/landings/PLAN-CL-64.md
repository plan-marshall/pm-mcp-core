# Landing Analysis: PLAN-CL-64 — The process designer: building-block catalogue, validation with dry run, placing and removal decision

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
pr: #1121 (merged by the merge queue as 0231fc8171311736c3ccdbde61ec04339d593f16, 2026-12-20)

> Landing record for PLAN-CL-64, a runbook-lane run (sender `rb-cl-64-process-designer-catalogue-and-placing`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1121 merged; the merge is 27 files (4973 insertions, 65 deletions). `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane, as for every lane message).
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps` all `done`, `self-review:clear`. `deliverables_done=4` of 4. The review numbers (8 CodeRabbit threads resolved, Sonar 0 open, 21,678 tests green at `17f2bf0e4`) are the lane's own, **not re-verified**.
- The lane waited out a CodeRabbit quota refusal (90 minutes) and a red `pm-core` test (`WorkerParametersTest.claude`, fixed on main by PLAN-CL-24's `03cb0ef0d`, merged in). The operator was asked twice; the answers are the lane's record.

## Surface delta (declared 19, realized 27)

`expansion_detected`: 15 added, 7 declared paths not in the merge. **None of the omissions matters:** `RoleCatalog.java` and `PrimitiveRegistry.java` (the spec said an accessor "may be added"; `RoleSet.effective()` and `PrimitiveRegistry.ids()` suffice), `WorkflowValidator.java`, `PlanInstanceComposer.java`, `PlanProcessStates.java`, `DefaultUnitLoader.java` (read and called only), and the implementation-watch file (no watch item is anchored on the designer).

Added (15): three ADRs (`workflow-unit/017`, `018`, `workflow-verify/051`) and `owed-outside.adoc` (R06, R11), `GrammarClause`, `GuardKind` and `WorkflowParser` (the spec's own HYPOTHESIS of a grammar registry built from the parser), `WorkflowStructure` (D4 needs it, the spec listed a test append only), `ProjectUnitLoader` (author check shared), `DeclarationBounds` and `EntityKindRegistry` (accessors made public), `DesignerFixtures` and three test baselines.

**Consequence for the epic:** `RoleCatalog.java` is no longer touched by this plan, so the weighted overlap of PLAN-CL-37 with PLAN-CL-64 (3.5) falls away.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 building block catalogue | shipped | built from `registry.ids()`, `RoleSet.effective()`, the resolver, `GuardKind`, `LinkRelation`/`LinkForm`, `DeclarationBounds` and `WorkflowParser.clauses()`; registry comparison, every-block-validates, digest controls and machine scope are tested. Caveats m1 to m3 |
| D2 validation with dry run | shipped, **partial** | every Done-when fixture is tested; "exactly as the level loads it" is not met (M1, m4, m5) |
| D3 placing and removal decision | shipped | every refusal code is tested with nothing written; conflict and unchanged control, machine removal breaking a project and the unchanged audit file are tested; it inherits M1 |
| D4 validate answer structure | shipped | loop, call, exit, entry and transitions are pinned against an independent line computation (`InvariantFixtures.lineOf`); wire names are in `workflow-verify.adoc` and ADR 051 |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `0231fc817`: no build, no test run, no write.
- **Verdict:** layer 1 consistent; layer 2 partial; layer 3 defects, **no blocker**: `BuildingBlockCatalogue`, `UnitValidation`, `UnitPlacement` and `WorkflowStructure` have no production caller (the routes are owed to plan-marshall-mcp). The orchestrator **re-read** M1 at the merge commit; the remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1 (minor)** "The digest changes after a placing" does not say whether a body-only edit counts. D2 says "returns every finding" while the parser refuses at the first error. The Expected Surface omits `WorkflowStructure` and the grammar tables.

### Layer 2 — Implemented

- **L2-1 (major, D2) Validation and placing skip the unit-file size cap both loaders enforce.** Re-read. `ProjectUnitLoader.java:275-288` refuses a file above `MAX_UNIT_FILE_BYTES` (1 048 576) with `unit_too_large`, `MachineUnitLoader.java:97-110` likewise. `UnitValidation.validate` (`UnitValidation.java:301-327`) goes `checkAuthor`, `parse`, format, `staticChecks`, `dryRun` with no byte check; `git grep` finds the constant and the code in the two loaders only. An oversized text validates, `decide` accepts it, `apply` writes it at machine level, the machine loader then refuses it, and a refused machine result refuses every project load. **Placed:** PLAN-CL-66 deliverable 3.
- **L2-2 (minor)** The catalogue digest ignores unit bodies (`BuildingBlockCatalogue.java:309-311`, `:1031-1048`; the test changes a description only). A body-only placing leaves the digest unchanged; arguable, since the catalogue does not show bodies. If the Done-when is read literally, it is a gap.
- **L2-3 (minor)** `UnitValidation.Request.kind` is a dead field; the invariants run only when a default exists (`UnitValidation.java:349`) while the loader checks every unit, and `pipeline` is passed where the loader passes `List.of()` (unverified against `CompiledInvariants`).

### Layer 3 — Correct

- **L3-1 (minor)** The "one source" claim for grammar is partly enforced: parser dispatch keeps literals, and `listsEveryGrammarKeyword` compares `clauses()` with `clauses()`. `locate()` can return a line of another unit's file. `withoutLevel` throws `IllegalStateException` where ADR 016 asks for a `Refused`. The conflict check reads the caller's in-memory resolver, with no compare-and-set between `decide` and `place`. `WorkflowStructure.isExit` names an exit after any `STEPPED_OUT` terminal id.
- **L3-2 (minor)** Tests: the machine role filter is untested; "every block validates" runs on the project catalogue only; the no-write test cannot fail (`validate` takes no path); D3 tests only a changed `type` for INV-GEN-1; the "no longer present" conflict is untested.
- **L3-3 (minor)** `hand-written-doubles.txt` gains `DesignerFixtures#MessageOutcome#1`: CLAUDE.md says no new hand-written fake and the baseline "may only fall".
- **Info** `UnitValidation.Result` carries no `WorkflowStructure`; validation does not flag a declared id that differs from the name while placing does; no ADR number collision; no determinism or confinement defect (confinement is `UnitNames`, PLAN-CL-63).

### Conformance

Deviates: R10 for the no-write test; the new hand-written double against the "may only fall" rule (L3-3). Conforms: ADR numbers unique, assertion messages, EasyMock otherwise, no dependency change.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`. Build server `down`; every build fell back to in-process.

## Routing

L2-1 becomes **PLAN-CL-66 deliverable 3** (staged, same package `process-designer`, same unit code; it had 2 deliverables, now 3). The minors stay here. L2-2 is the closest to a major: it is recorded as an Open Defect, not as a deliverable.

## Reconciliation actions

Row stamped (`pr 1121`, this landing, `rb-cl-64-process-designer-catalogue-and-placing`), `shipped`, archived; inbox message `-001` archived; `epic.md` Open Defect entry written. Dependants: PLAN-CL-66 (now 3 deliverables, still waits on PLAN-CL-82), CL-37 (overlap on `RoleCatalog.java` is gone).
