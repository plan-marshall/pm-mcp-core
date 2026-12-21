<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-kit`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-kit`, and `git add` the result. -->

# Queue view: The kit: registry, intake, ecosystems, levels, local upstream servers and its fetches

## START HERE

**Resume anchor**: PLAN-KIT-05 (kit-selection-data, runbook) is RUNNING (operator confirmed 2026-12-21). Scope is 1, so no free slot and no plan left staged in this epic. KIT-04 shipped (#1128), no majors; its minors are one Watch, and the lane's dropped 288-file pre-commit rewrite is still owed as its own cleanup commit. KIT-02's three majors (M-A, M-B, M-C) still await the operator's word. The second decompose (registry stores, intake driver, levels engine, per-task selection, technology evidence) is not staged. The ledger commits f10b241e3 and later are not yet landed (PR 1134 belongs to another session); run land when it has settled. Next after KIT-05 lands: /plan-orchestrator analyze slug=pm-mcp-core-kit.
**Phase**: orchestrating
**Archived**: 4 rows in queue/archive/, 4 files in plans/archive/ and 2 charters in workstreams/archive/
**Running**:
- PLAN-KIT-05 (WS-03)
**Queue** (staged, in order):
- (empty)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-KIT-05 | WS-03 | running | doc/Traceability.adoc; doc/implementation-watch/store-schemas.adoc; doc/plans/README.adoc; doc/plans/owed-outside.adoc; pm-core/doc/adr/core-config/NNN-an-absent-kit-is-not-an-empty-kit.adoc; pm-core/doc/developer/core-config.adoc; pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java; pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java; pm-core/src/main/java/de/planmarshall/core/kit/DefaultKit.java; pm-core/src/main/java/de/planmarshall/core/kit/DefaultKitSelection.java; pm-core/src/main/java/de/planmarshall/core/kit/package-info.java; pm-core/src/main/resources/de/planmarshall/core/config/local-config.schema.json; pm-core/src/test/java/de/planmarshall/core/config/ProjectKitTest.java; pm-core/src/test/java/de/planmarshall/core/kit/DefaultKitSelectionTest.java; pm-core/src/test/resources/de/planmarshall/core/config/kit/; pm-runtime/doc/developer/runtime-config.adoc; pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java; pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json; pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationSchemaParityTest.java | runbook |
