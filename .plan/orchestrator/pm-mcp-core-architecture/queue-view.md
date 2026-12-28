<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: PLAN-AR-34 has landed (#1313), is analyzed and archived. PLAN-AR-33 (seven deliverables) runs since 2026-12-27 as /land-spec, pull request #1308; it is the last plan of this epic unless its landing leaves work. Nothing is staged, one slot is free. NEXT ACTION: when the landing message of PLAN-AR-33 is in the inbox, analyze it, place its leftovers together with the two false sentences of PLAN-AR-34 (Open Defects), and land the ledger.
OPERATOR DECISIONS: accept the points under Open in closing-register.md (recommended).
RUNNER: every next plan is handed over as /land-spec on Fable until further notice (operator, 2026-12-22); the ledger is landed before the hand-off.
BEFORE THE CLOSE: the operator's word on the register; then close on the operator's word.
**Phase**: orchestrating
**Archived**: 33 rows in queue/archive/, 33 files in plans/archive/ and 5 charters in workstreams/archive/
**Running**:
- PLAN-AR-33 (WS-06-recorded-red-leftovers)
**Queue** (staged, in order):
- (empty)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-33 | WS-06-recorded-red-leftovers | running | doc/Traceability.adoc; doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc; doc/plans/owed-outside.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; pm-core/doc/adr/core-build/003-the-six-remaining-parsers-and-their-deliberate-changes.adoc; pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc; pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc; pm-core/doc/developer/core-build.adoc; pm-core/doc/developer/core-buildsystem.adoc; pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java; pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/JestFailureEvidence.java; pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/NpmTool.java; pm-core/src/main/java/de/planmarshall/core/build/PopulationCheck.java; pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/PythonFailureEvidence.java; pm-core/src/main/resources/catalogues/build-systems.json; pm-core/src/test/java/de/planmarshall/core/build/EslintOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/FootprintLabelsTest.java; pm-core/src/test/java/de/planmarshall/core/build/GradleOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/JestFailureEvidenceTest.java; pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/PopulationCheckTest.java; pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/PythonFailureEvidenceTest.java; pm-core/src/test/java/de/planmarshall/core/build/TypeScriptOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordsParityTest.java; pm-runtime/doc/adr/runtime-job/016-the-npm-passing-summary-is-the-success-marker.adoc; pm-runtime/doc/developer/runtime-job.adoc; pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/SeededWaitBudget.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildOutputParserTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java | runbook |
