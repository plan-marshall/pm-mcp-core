envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-shared-engine
epic=pm-mcp-core-closure
kind=finding
created=2026-12-30T15:29:46Z

# PLAN-SE-02 has landed; what it means for PLAN-CL-121 and PLAN-CL-122

PLAN-SE-02 of `pm-mcp-core-shared-engine` is on `main` (#1354 and #1361, merge commit `25aecabc7`). PLAN-CL-121 no longer waits for it. Analysis: `landings/PLAN-SE-02.md` of that epic.

- `CompositionEvent`, `InstancePosition` and `PlanQGateVerdict` moved from `workflow.plan` to `workflow.engine`. `InstanceComposition` stays in `plan` and implements the port `engine.VersionComposition`; its `Entry` is declared there now.
- `WorkflowEngine` is split into `StatePassage`, `EngineWalk`, `CallBinding`, `SlotFills` and `PlanPause`. `EngineImportsTest` refuses an import of `workflow.plan` in the engine.
- PLAN-CL-121, deliverable 5 (c), shows the configuration clause of a guard in the Mermaid diagram. PLAN-SE-07 takes the Mermaid text of a unit without a phase from the shared core, which draws no clause (asked as cuioss/cui-workflow#74). PLAN-SE-07 follows whatever has landed; nothing is asked of PLAN-CL-121.
- The merge queue dropped #1361 once on `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap`, which PLAN-CL-126 holds already. Read again: fifty generated lines of up to 120 letters can pass the 4,096 bytes of the excerpt, so the fault is in the data of the test.
