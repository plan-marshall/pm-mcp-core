envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-shared-engine
epic=pm-mcp-core-kit
kind=finding
created=2026-12-30T15:29:47Z

# PLAN-SE-02 has landed; what it means for PLAN-KIT-16 and PLAN-KIT-18

PLAN-SE-02 of `pm-mcp-core-shared-engine` is on `main` (#1354 and #1361, merge commit `25aecabc7`), so neither plan waits for it any more.

- `CompositionEvent` and `InstancePosition` moved from `workflow.plan` to `workflow.engine`. The claim of PLAN-KIT-16 that cites `CompositionEvent.java:49` in `workflow/plan/` is to be read again. `InstanceComposition` stays in `plan`.
- `EngineImportsTest` refuses an import of `workflow.plan` in the engine; what the engine asks of a composition stands behind its port `VersionComposition`.
- Unchanged: PLAN-KIT-16 lands before PLAN-SE-06 or starts after it.
